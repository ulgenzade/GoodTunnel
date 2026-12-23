use crate::config::{normalize_domain, validate_bootstrap_ip, validate_custom_doh_url};
use crate::models::{built_in_doh_presets, AppConfig, DnsLogEntry};
use reqwest::{header, Client, Url};
use std::collections::{HashMap, HashSet, VecDeque};
use std::net::{IpAddr, Ipv4Addr, SocketAddr};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::Arc;
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};
use tokio::net::UdpSocket;
use tokio::sync::{broadcast, Mutex, RwLock};
use tokio::task::JoinHandle;

const CACHE_MAX_ENTRIES: usize = 1024;
const DNS_LOG_MAX_ENTRIES: usize = 40;
const DNS_TYPE_A: u16 = 1;
const DNS_TYPE_AAAA: u16 = 28;
const DNS_TYPE_HTTPS: u16 = 65;

const BUILT_IN_ADBLOCK_DOMAINS: &[&str] = &[
    "doubleclick.net",
    "googlesyndication.com",
    "googleadservices.com",
    "adservice.google.com",
    "pagead2.googlesyndication.com",
    "ads.pubmatic.com",
    "adnxs.com",
    "taboola.com",
    "outbrain.com",
    "criteo.com",
    "criteo.net",
    "scorecardresearch.com",
    "quantserve.com",
    "hotjar.com",
    "mixpanel.com",
    "amplitude.com",
    "analytics.tiktok.com",
    "ads-twitter.com",
    "analytics.twitter.com",
    "pixel.facebook.com",
    "tr.snapchat.com",
    "bat.bing.com",
    "unityads.unity3d.com",
    "applovin.com",
    "chartboost.com",
    "admob.com",
    "popads.net",
    "popcash.net",
    "propellerads.com",
    "exoclick.com",
    "moatads.com",
];

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct DnsQuestion {
    pub id: u16,
    pub domain: String,
    pub qtype: u16,
    pub qclass: u16,
    pub question_end: usize,
}

#[derive(Debug, Clone)]
pub struct ResolvedDohConfig {
    pub preset_id: String,
    pub endpoint: String,
    pub bootstrap_ip: Option<IpAddr>,
    pub failover: Option<(String, Option<IpAddr>)>,
    pub ad_block_enabled: bool,
    pub whitelist: HashSet<String>,
    pub custom_blocklist: HashSet<String>,
}

impl ResolvedDohConfig {
    pub fn from_app_config(cfg: &AppConfig) -> Self {
        let presets = built_in_doh_presets();
        let preset_id = cfg.selected_dns_preset_id.to_ascii_lowercase();

        let (endpoint, bootstrap_ip, failover) = if preset_id == "custom" {
            let valid_url = validate_custom_doh_url(&cfg.custom_doh_url).ok();
            let valid_ip = validate_bootstrap_ip(&cfg.custom_doh_bootstrap_ip)
                .ok()
                .flatten();
            if let Some(u) = valid_url {
                (u.to_string(), valid_ip, None)
            } else {
                // Özel URL geçersizse gizlilik dostu varsayılan yerine Cloudflare'e güvenli düşüş
                (
                    "https://cloudflare-dns.com/dns-query".to_string(),
                    Some(IpAddr::V4(Ipv4Addr::new(1, 1, 1, 1))),
                    None,
                )
            }
        } else {
            let chosen = presets
                .iter()
                .find(|p| p.id == preset_id)
                .or_else(|| presets.first());
            match chosen {
                Some(p) => {
                    let b_ip = p.bootstrap_ip.parse::<IpAddr>().ok();
                    let fo = p.failover_id.as_ref().and_then(|fid| {
                        presets.iter().find(|x| &x.id == fid).map(|fp| {
                            (fp.endpoint.clone(), fp.bootstrap_ip.parse::<IpAddr>().ok())
                        })
                    });
                    (p.endpoint.clone(), b_ip, fo)
                }
                None => (
                    "https://cloudflare-dns.com/dns-query".to_string(),
                    Some(IpAddr::V4(Ipv4Addr::new(1, 1, 1, 1))),
                    Some((
                        "https://dns.google/dns-query".to_string(),
                        Some(IpAddr::V4(Ipv4Addr::new(8, 8, 8, 8))),
                    )),
                ),
            }
        };

        let whitelist = cfg
            .ad_block_whitelist
            .iter()
            .filter_map(|d| normalize_domain(d))
            .collect();
        let custom_blocklist = cfg
            .ad_block_custom_blocklist
            .iter()
            .filter_map(|d| normalize_domain(d))
            .collect();

        Self {
            preset_id,
            endpoint,
            bootstrap_ip,
            failover,
            ad_block_enabled: cfg.ad_block_enabled,
            whitelist,
            custom_blocklist,
        }
    }
}

pub fn domain_matches_suffix(domain: &str, rule: &str) -> bool {
    domain == rule
        || (domain.len() > rule.len()
            && domain.ends_with(rule)
            && domain.as_bytes()[domain.len() - rule.len() - 1] == b'.')
}

pub fn is_ad_blocked(
    domain: &str,
    ad_block_enabled: bool,
    whitelist: &HashSet<String>,
    custom_blocklist: &HashSet<String>,
) -> bool {
    if !ad_block_enabled {
        return false;
    }
    let d = domain.trim_end_matches('.').to_ascii_lowercase();
    if d.is_empty() {
        return false;
    }
    if whitelist.iter().any(|w| domain_matches_suffix(&d, w)) {
        return false;
    }
    if custom_blocklist.iter().any(|b| domain_matches_suffix(&d, b)) {
        return true;
    }
    BUILT_IN_ADBLOCK_DOMAINS
        .iter()
        .any(|b| domain_matches_suffix(&d, b))
}

pub fn parse_dns_question(packet: &[u8]) -> Option<DnsQuestion> {
    if packet.len() < 17 {
        return None;
    }
    let id = u16::from_be_bytes([packet[0], packet[1]]);
    let qdcount = u16::from_be_bytes([packet[4], packet[5]]);
    if qdcount == 0 {
        return None;
    }
    let mut pos = 12usize;
    let mut labels = Vec::new();
    let mut jumped = false;
    let mut end_pos = 0usize;
    let mut steps = 0usize;

    loop {
        if pos >= packet.len() || steps > 128 {
            return None;
        }
        steps += 1;
        let len = packet[pos];
        if len == 0 {
            if !jumped {
                end_pos = pos + 1;
            }
            break;
        }
        if (len & 0xC0) == 0xC0 {
            if pos + 1 >= packet.len() {
                return None;
            }
            if !jumped {
                end_pos = pos + 2;
                jumped = true;
            }
            let ptr = (((len & 0x3F) as usize) << 8) | (packet[pos + 1] as usize);
            pos = ptr;
            continue;
        }
        let l = len as usize;
        if pos + 1 + l > packet.len() {
            return None;
        }
        let label = std::str::from_utf8(&packet[pos + 1..pos + 1 + l]).ok()?;
        labels.push(label.to_ascii_lowercase());
        pos += 1 + l;
    }

    if end_pos + 4 > packet.len() || labels.is_empty() {
        return None;
    }
    let qtype = u16::from_be_bytes([packet[end_pos], packet[end_pos + 1]]);
    let qclass = u16::from_be_bytes([packet[end_pos + 2], packet[end_pos + 3]]);
    Some(DnsQuestion {
        id,
        domain: labels.join("."),
        qtype,
        qclass,
        question_end: end_pos + 4,
    })
}

pub fn build_dns_query(id: u16, domain: &str, qtype: u16) -> Result<Vec<u8>, String> {
    let mut buf = Vec::with_capacity(64);
    buf.extend_from_slice(&id.to_be_bytes());
    buf.extend_from_slice(&[0x01, 0x00]); // RD=1
    buf.extend_from_slice(&[0x00, 0x01]); // QDCOUNT=1
    buf.extend_from_slice(&[0x00, 0x00, 0x00, 0x00, 0x00, 0x00]);
    for label in domain.trim_end_matches('.').split('.') {
        if label.is_empty() || label.len() > 63 {
            return Err("Geçersiz domain etiketi".to_string());
        }
        buf.push(label.len() as u8);
        buf.extend_from_slice(label.as_bytes());
    }
    buf.push(0);
    buf.extend_from_slice(&qtype.to_be_bytes());
    buf.extend_from_slice(&1u16.to_be_bytes()); // IN
    Ok(buf)
}

pub fn build_empty_response(query: &[u8], question_end: usize, rcode: u8) -> Vec<u8> {
    let mut resp = Vec::with_capacity(question_end);
    resp.extend_from_slice(&query[..question_end]);
    if resp.len() >= 12 {
        resp[2] = 0x81; // QR=1, RD=1
        resp[3] = 0x80 | (rcode & 0x0F); // RA=1, RCODE
        resp[6] = 0;
        resp[7] = 0;
        resp[8] = 0;
        resp[9] = 0;
        resp[10] = 0;
        resp[11] = 0;
    }
    resp
}

pub fn build_nodata_response(query: &[u8], question_end: usize) -> Vec<u8> {
    build_empty_response(query, question_end, 0)
}

pub fn build_nxdomain_response(query: &[u8], question_end: usize) -> Vec<u8> {
    build_empty_response(query, question_end, 3)
}

pub fn extract_first_ipv4_answer(response: &[u8]) -> Option<Ipv4Addr> {
    if response.len() < 12 {
        return None;
    }
    let qdcount = u16::from_be_bytes([response[4], response[5]]) as usize;
    let ancount = u16::from_be_bytes([response[6], response[7]]) as usize;
    let mut pos = 12usize;
    for _ in 0..qdcount {
        pos = skip_dns_name(response, pos)?;
        pos += 4;
        if pos > response.len() {
            return None;
        }
    }
    for _ in 0..ancount {
        pos = skip_dns_name(response, pos)?;
        if pos + 10 > response.len() {
            return None;
        }
        let rtype = u16::from_be_bytes([response[pos], response[pos + 1]]);
        let rdlen = u16::from_be_bytes([response[pos + 8], response[pos + 9]]) as usize;
        pos += 10;
        if pos + rdlen > response.len() {
            return None;
        }
        if rtype == DNS_TYPE_A && rdlen == 4 {
            return Some(Ipv4Addr::new(
                response[pos],
                response[pos + 1],
                response[pos + 2],
                response[pos + 3],
            ));
        }
        pos += rdlen;
    }
    None
}

pub fn extract_min_ttl(response: &[u8]) -> u64 {
    if response.len() < 12 {
        return 60;
    }
    let qdcount = u16::from_be_bytes([response[4], response[5]]) as usize;
    let ancount = u16::from_be_bytes([response[6], response[7]]) as usize;
    let mut pos = 12usize;
    for _ in 0..qdcount {
        let Some(next) = skip_dns_name(response, pos) else {
            return 60;
        };
        pos = next + 4;
        if pos > response.len() {
            return 60;
        }
    }
    let mut min_ttl: Option<u32> = None;
    for _ in 0..ancount {
        let Some(next) = skip_dns_name(response, pos) else {
            break;
        };
        pos = next;
        if pos + 10 > response.len() {
            break;
        }
        let ttl = u32::from_be_bytes([
            response[pos + 4],
            response[pos + 5],
            response[pos + 6],
            response[pos + 7],
        ]);
        let rdlen = u16::from_be_bytes([response[pos + 8], response[pos + 9]]) as usize;
        pos += 10 + rdlen;
        min_ttl = Some(match min_ttl {
            Some(cur) => cur.min(ttl),
            None => ttl,
        });
    }
    min_ttl.unwrap_or(60).clamp(15, 600) as u64
}

fn skip_dns_name(packet: &[u8], mut pos: usize) -> Option<usize> {
    let mut steps = 0;
    loop {
        if pos >= packet.len() || steps > 128 {
            return None;
        }
        steps += 1;
        let len = packet[pos];
        if len == 0 {
            return Some(pos + 1);
        }
        if (len & 0xC0) == 0xC0 {
            return if pos + 1 < packet.len() {
                Some(pos + 2)
            } else {
                None
            };
        }
        pos += 1 + (len as usize);
    }
}

fn qtype_label(qtype: u16) -> &'static str {
    match qtype {
        1 => "A",
        28 => "AAAA",
        5 => "CNAME",
        15 => "MX",
        16 => "TXT",
        65 => "HTTPS",
        _ => "OTHER",
    }
}

fn now_epoch_ms() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as u64)
        .unwrap_or(0)
}

#[derive(Clone)]
pub struct LiveDnsMonitor {
    entries: Arc<Mutex<VecDeque<DnsLogEntry>>>,
}

impl Default for LiveDnsMonitor {
    fn default() -> Self {
        Self::new()
    }
}

impl LiveDnsMonitor {
    pub fn new() -> Self {
        Self {
            entries: Arc::new(Mutex::new(VecDeque::with_capacity(DNS_LOG_MAX_ENTRIES))),
        }
    }

    pub async fn record(&self, domain: &str, qtype: u16, action: &str, latency_ms: u64) {
        let mut guard = self.entries.lock().await;
        if guard.len() >= DNS_LOG_MAX_ENTRIES {
            guard.pop_front();
        }
        guard.push_back(DnsLogEntry {
            timestamp_ms: now_epoch_ms(),
            domain: domain.to_string(),
            qtype: qtype_label(qtype).to_string(),
            action: action.to_string(),
            latency_ms,
        });
    }

    pub async fn snapshot(&self) -> Vec<DnsLogEntry> {
        let guard = self.entries.lock().await;
        guard.iter().rev().cloned().collect()
    }

    pub async fn clear(&self) {
        let mut guard = self.entries.lock().await;
        guard.clear();
    }
}

struct CacheEntry {
    response: Vec<u8>,
    expires_at: Instant,
    generation: u64,
}

struct DohInner {
    config: RwLock<ResolvedDohConfig>,
    generation: AtomicU64,
    cache: Mutex<HashMap<(String, u16), CacheEntry>>,
    in_flight: Mutex<HashMap<(String, u16), broadcast::Sender<Result<Vec<u8>, String>>>>,
    clients: Mutex<HashMap<String, Client>>,
    monitor: LiveDnsMonitor,
}

#[derive(Clone)]
pub struct LocalDohProxy {
    inner: Arc<DohInner>,
    running_port: Arc<RwLock<Option<u16>>>,
    stop_flag: Arc<AtomicBool>,
    task: Arc<Mutex<Option<JoinHandle<()>>>>,
}

impl LocalDohProxy {
    pub fn new(initial_config: &AppConfig, monitor: LiveDnsMonitor) -> Self {
        Self {
            inner: Arc::new(DohInner {
                config: RwLock::new(ResolvedDohConfig::from_app_config(initial_config)),
                generation: AtomicU64::new(1),
                cache: Mutex::new(HashMap::new()),
                in_flight: Mutex::new(HashMap::new()),
                clients: Mutex::new(HashMap::new()),
                monitor,
            }),
            running_port: Arc::new(RwLock::new(None)),
            stop_flag: Arc::new(AtomicBool::new(false)),
            task: Arc::new(Mutex::new(None)),
        }
    }

    pub async fn update_config(&self, app_config: &AppConfig) {
        let resolved = ResolvedDohConfig::from_app_config(app_config);
        {
            let mut guard = self.inner.config.write().await;
            *guard = resolved;
        }
        self.inner.generation.fetch_add(1, Ordering::SeqCst);
        self.inner.cache.lock().await.clear();
        self.inner.clients.lock().await.clear();
    }

    pub async fn current_bootstrap_ip(&self) -> Option<IpAddr> {
        self.inner.config.read().await.bootstrap_ip
    }

    pub async fn current_port(&self) -> Option<u16> {
        *self.running_port.read().await
    }

    pub async fn start_udp(&self) -> Result<u16, String> {
        if let Some(port) = self.current_port().await {
            return Ok(port);
        }
        let socket = UdpSocket::bind(SocketAddr::from((Ipv4Addr::LOCALHOST, 0)))
            .await
            .map_err(|e| format!("Yerel DoH UDP soketi açılamadı: {e}"))?;
        let port = socket
            .local_addr()
            .map_err(|e| format!("Yerel DoH portu alınamadı: {e}"))?
            .port();
        self.stop_flag.store(false, Ordering::SeqCst);
        *self.running_port.write().await = Some(port);

        let socket = Arc::new(socket);
        let inner = self.inner.clone();
        let stop_flag = self.stop_flag.clone();
        let handle = tokio::spawn(async move {
            let mut buf = vec![0u8; 4096];
            while !stop_flag.load(Ordering::Relaxed) {
                let recv = tokio::time::timeout(
                    Duration::from_millis(250),
                    socket.recv_from(&mut buf),
                )
                .await;
                let Ok(Ok((len, peer))) = recv else {
                    continue;
                };
                let query = buf[..len].to_vec();
                let sock_clone = socket.clone();
                let inner_clone = inner.clone();
                tokio::spawn(async move {
                    if let Ok(resp) = handle_dns_query(inner_clone, &query).await {
                        let _ = sock_clone.send_to(&resp, peer).await;
                    }
                });
            }
        });
        *self.task.lock().await = Some(handle);
        Ok(port)
    }

    pub async fn stop_udp(&self) {
        self.stop_flag.store(true, Ordering::SeqCst);
        if let Some(handle) = self.task.lock().await.take() {
            handle.abort();
        }
        *self.running_port.write().await = None;
    }

    /// Tanılama tarayıcısı için DoH üzerinden hızlı A kaydı çözümleme.
    pub async fn resolve_a_record(&self, domain: &str) -> Result<Ipv4Addr, String> {
        if let Ok(ip) = domain.parse::<Ipv4Addr>() {
            return Ok(ip);
        }
        let query = build_dns_query(rand::random::<u16>(), domain, DNS_TYPE_A)?;
        let resp = handle_dns_query(self.inner.clone(), &query).await?;
        extract_first_ipv4_answer(&resp)
            .ok_or_else(|| format!("DNS A kaydı çözülemedi: {domain}"))
    }
}

async fn get_or_build_client(
    inner: &DohInner,
    endpoint: &str,
    bootstrap_ip: Option<IpAddr>,
) -> Result<Client, String> {
    let key = format!(
        "{}|{}",
        endpoint,
        bootstrap_ip.map(|ip| ip.to_string()).unwrap_or_default()
    );
    {
        let clients = inner.clients.lock().await;
        if let Some(c) = clients.get(&key) {
            return Ok(c.clone());
        }
    }
    let mut builder = Client::builder()
        .use_rustls_tls()
        .timeout(Duration::from_millis(4500))
        .connect_timeout(Duration::from_millis(2500))
        .pool_idle_timeout(Duration::from_secs(60));

    if let (Some(ip), Ok(url)) = (bootstrap_ip, Url::parse(endpoint)) {
        if let Some(host) = url.host_str() {
            if host.parse::<IpAddr>().is_err() {
                builder = builder.resolve(host, SocketAddr::new(ip, url.port().unwrap_or(443)));
            }
        }
    }

    let client = builder
        .build()
        .map_err(|e| format!("DoH HTTP istemcisi oluşturulamadı: {e}"))?;
    let mut clients = inner.clients.lock().await;
    clients.insert(key, client.clone());
    Ok(client)
}

async fn post_doh_wire(
    inner: &DohInner,
    endpoint: &str,
    bootstrap_ip: Option<IpAddr>,
    wire_query: &[u8],
) -> Result<Vec<u8>, String> {
    let client = get_or_build_client(inner, endpoint, bootstrap_ip).await?;
    let mut last_err = String::new();

    for attempt in 0..2 {
        let mut req = client
            .post(endpoint)
            .header(header::CONTENT_TYPE, "application/dns-message")
            .header(header::ACCEPT, "application/dns-message")
            .body(wire_query.to_vec());
        if attempt == 1 {
            req = req.header(header::CONNECTION, "close");
        }
        match req.send().await {
            Ok(resp) if resp.status().is_success() => match resp.bytes().await {
                Ok(bytes) if bytes.len() >= 12 => return Ok(bytes.to_vec()),
                Ok(_) => last_err = "Kısa DNS yanıtı alındı".to_string(),
                Err(e) => last_err = format!("DNS gövde hatası: {e}"),
            },
            Ok(resp) => last_err = format!("DoH HTTP {}", resp.status().as_u16()),
            Err(e) => last_err = format!("DoH bağlantı hatası: {e}"),
        }
    }
    Err(last_err)
}

async fn handle_dns_query(inner: Arc<DohInner>, query: &[u8]) -> Result<Vec<u8>, String> {
    let start = Instant::now();
    let question = match parse_dns_question(query) {
        Some(q) => q,
        None => return Err("Geçersiz DNS paketi".to_string()),
    };

    let cfg = inner.config.read().await.clone();

    // 0ms NODATA fast-path: AAAA ve HTTPS kayıtlarını anında boş döndür (IPv6 / QUIC takılmalarını önler)
    if question.qtype == DNS_TYPE_AAAA || question.qtype == DNS_TYPE_HTTPS {
        inner
            .monitor
            .record(&question.domain, question.qtype, "NODATA (0ms)", 0)
            .await;
        return Ok(build_nodata_response(query, question.question_end));
    }

    // AdBlock kontrolü
    if is_ad_blocked(
        &question.domain,
        cfg.ad_block_enabled,
        &cfg.whitelist,
        &cfg.custom_blocklist,
    ) {
        inner
            .monitor
            .record(&question.domain, question.qtype, "ENGELLENDİ", 0)
            .await;
        return Ok(build_nxdomain_response(query, question.question_end));
    }

    let cache_key = (question.domain.clone(), question.qtype);
    let current_gen = inner.generation.load(Ordering::SeqCst);

    // Cache kontrolü
    {
        let mut cache = inner.cache.lock().await;
        if let Some(entry) = cache.get(&cache_key) {
            if entry.generation == current_gen && entry.expires_at > Instant::now() {
                let mut resp = entry.response.clone();
                if resp.len() >= 2 {
                    resp[0..2].copy_from_slice(&question.id.to_be_bytes());
                }
                let elapsed = start.elapsed().as_millis() as u64;
                inner
                    .monitor
                    .record(&question.domain, question.qtype, "ÖNBELLEK", elapsed)
                    .await;
                return Ok(resp);
            }
            cache.remove(&cache_key);
        }
    }

    // Single-flight coalescing
    let mut rx_opt = None;
    let mut tx_opt = None;
    {
        let mut in_flight = inner.in_flight.lock().await;
        if let Some(existing_tx) = in_flight.get(&cache_key) {
            rx_opt = Some(existing_tx.subscribe());
        } else {
            let (tx, _rx) = broadcast::channel(4);
            in_flight.insert(cache_key.clone(), tx.clone());
            tx_opt = Some(tx);
        }
    }

    if let Some(mut rx) = rx_opt {
        let shared = rx
            .recv()
            .await
            .map_err(|_| "Single-flight DNS kanalı kapandı".to_string())??;
        let mut resp = shared;
        if resp.len() >= 2 {
            resp[0..2].copy_from_slice(&question.id.to_be_bytes());
        }
        return Ok(resp);
    }

    // Transaction ID'yi 0 yap (DoH önbellek dostu)
    let mut wire = query.to_vec();
    if wire.len() >= 2 {
        wire[0] = 0;
        wire[1] = 0;
    }

    let mut result = post_doh_wire(&inner, &cfg.endpoint, cfg.bootstrap_ip, &wire).await;
    if result.is_err() {
        if let Some((fo_url, fo_ip)) = &cfg.failover {
            result = post_doh_wire(&inner, fo_url, *fo_ip, &wire).await;
        }
    }

    if let Ok(ref resp_bytes) = result {
        if inner.generation.load(Ordering::SeqCst) == current_gen {
            let ttl_secs = extract_min_ttl(resp_bytes);
            let mut cache = inner.cache.lock().await;
            if cache.len() >= CACHE_MAX_ENTRIES {
                if let Some(first_key) = cache.keys().next().cloned() {
                    cache.remove(&first_key);
                }
            }
            cache.insert(
                cache_key.clone(),
                CacheEntry {
                    response: resp_bytes.clone(),
                    expires_at: Instant::now() + Duration::from_secs(ttl_secs),
                    generation: current_gen,
                },
            );
        }
    }

    {
        let mut in_flight = inner.in_flight.lock().await;
        in_flight.remove(&cache_key);
    }
    if let Some(tx) = tx_opt {
        let _ = tx.send(result.clone());
    }

    let elapsed = start.elapsed().as_millis() as u64;
    let action = if result.is_ok() { "DoH" } else { "HATA" };
    inner
        .monitor
        .record(&question.domain, question.qtype, action, elapsed)
        .await;

    let mut final_resp = result?;
    if final_resp.len() >= 2 {
        final_resp[0..2].copy_from_slice(&question.id.to_be_bytes());
    }
    Ok(final_resp)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn builds_and_parses_dns_question() {
        let pkt = build_dns_query(0x1234, "example.com", DNS_TYPE_A).unwrap();
        let q = parse_dns_question(&pkt).unwrap();
        assert_eq!(q.id, 0x1234);
        assert_eq!(q.domain, "example.com");
        assert_eq!(q.qtype, DNS_TYPE_A);
        assert_eq!(q.qclass, 1);
    }

    #[test]
    fn nodata_and_nxdomain_responses_set_flags() {
        let pkt = build_dns_query(0xABCD, "example.org", DNS_TYPE_AAAA).unwrap();
        let q = parse_dns_question(&pkt).unwrap();
        let nodata = build_nodata_response(&pkt, q.question_end);
        assert_eq!(nodata[0..2], [0xAB, 0xCD]);
        assert_eq!(nodata[2] & 0x80, 0x80); // QR=1
        assert_eq!(nodata[3] & 0x0F, 0); // NOERROR

        let nx = build_nxdomain_response(&pkt, q.question_end);
        assert_eq!(nx[3] & 0x0F, 3); // NXDOMAIN
    }

    #[test]
    fn adblock_respects_subdomain_and_whitelist() {
        let mut wl = HashSet::new();
        wl.insert("allowed.doubleclick.net".to_string());
        let mut bl = HashSet::new();
        bl.insert("tracker.example".to_string());

        assert!(is_ad_blocked("ads.doubleclick.net", true, &wl, &bl));
        assert!(!is_ad_blocked("allowed.doubleclick.net", true, &wl, &bl));
        assert!(is_ad_blocked("sub.tracker.example", true, &wl, &bl));
        assert!(!is_ad_blocked("ads.doubleclick.net", false, &wl, &bl));
    }

    #[test]
    fn doh_failover_is_privacy_respecting() {
        let mut cfg = AppConfig::default();
        cfg.selected_dns_preset_id = "cloudflare".to_string();
        assert!(ResolvedDohConfig::from_app_config(&cfg).failover.is_some());

        cfg.selected_dns_preset_id = "google".to_string();
        assert!(ResolvedDohConfig::from_app_config(&cfg).failover.is_some());

        for private_id in ["quad9", "adguard", "mullvad", "controld", "custom"] {
            cfg.selected_dns_preset_id = private_id.to_string();
            assert!(
                ResolvedDohConfig::from_app_config(&cfg).failover.is_none(),
                "{private_id} failover olmamalı"
            );
        }
    }
}
