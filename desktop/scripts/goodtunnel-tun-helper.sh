#!/usr/bin/env bash
set -euo pipefail

# GoodTunnel Linux TUN Helper
# Runs via pkexec with strict trap cleanup so routes/DNS are always restored.

TUN_IFACE="gtun0"
TUN_IP="198.18.0.1"
FAKE_DNS_IP="198.18.0.2"
ROUTE_TABLE="200"
TUN_MARK="0x168" # 360 (matches hev-socks5-tunnel.yml mark)
CIADPI_LOG="/tmp/goodtunnel-ciadpi.log"
HEV_LOG="/tmp/goodtunnel-hev.log"

CIADPI_BIN=""
HEV_BIN=""
HEV_CONFIG=""
SOCKS_PORT=""
DOH_PORT=""
DOH_IP=""
DROP_QUIC="0"
PARENT_PID=""
CIADPI_ARGS=()

while [[ $# -gt 0 ]]; do
  case "$1" in
    --ciadpi) CIADPI_BIN="$2"; shift 2 ;;
    --hev) HEV_BIN="$2"; shift 2 ;;
    --hev-config) HEV_CONFIG="$2"; shift 2 ;;
    --socks-port) SOCKS_PORT="$2"; shift 2 ;;
    --doh-port) DOH_PORT="$2"; shift 2 ;;
    --doh-ip) DOH_IP="$2"; shift 2 ;;
    --drop-quic) DROP_QUIC="$2"; shift 2 ;;
    --parent-pid) PARENT_PID="$2"; shift 2 ;;
    --) shift; CIADPI_ARGS=("$@"); break ;;
    *) echo "ERROR: Bilinmeyen parametre: $1"; exit 1 ;;
  esac
done

if [[ -z "$CIADPI_BIN" || -z "$HEV_BIN" || -z "$HEV_CONFIG" || -z "$SOCKS_PORT" || -z "$DOH_PORT" ]]; then
  echo "ERROR: Eksik TUN parametresi."
  exit 1
fi

DEFAULT_ROUTE="$(ip -4 route show default | head -n1 || true)"
WAN_GW="$(awk '{for(i=1;i<=NF;i++) if($i=="via") {print $(i+1); exit}}' <<<"$DEFAULT_ROUTE")"
WAN_DEV="$(awk '{for(i=1;i<=NF;i++) if($i=="dev") {print $(i+1); exit}}' <<<"$DEFAULT_ROUTE")"

if [[ -z "$WAN_DEV" ]]; then
  echo "ERROR: Varsayilan IPv4 ag arayuzu bulunamadi."
  exit 1
fi

WAN_IP="$(ip -4 -o addr show dev "$WAN_DEV" scope global | awk '{split($4,a,"/"); print a[1]; exit}')"
if [[ -z "$WAN_IP" ]]; then
  echo "ERROR: $WAN_DEV uzerinde IPv4 adresi bulunamadi."
  exit 1
fi

PREV_ROUTE_LOCALNET="$(cat /proc/sys/net/ipv4/conf/all/route_localnet 2>/dev/null || echo 0)"
RESOLV_BACKUP=""
USED_RESOLVECTL="0"
FW_BACKEND=""
CIADPI_PID=""
HEV_PID=""
CLEANED="0"

cleanup() {
  if [[ "$CLEANED" == "1" ]]; then
    return
  fi
  CLEANED="1"

  # Stop child processes
  if [[ -n "$HEV_PID" ]]; then kill -TERM "$HEV_PID" 2>/dev/null || true; fi
  if [[ -n "$CIADPI_PID" ]]; then kill -TERM "$CIADPI_PID" 2>/dev/null || true; fi
  sleep 0.2
  if [[ -n "$HEV_PID" ]]; then kill -KILL "$HEV_PID" 2>/dev/null || true; fi
  if [[ -n "$CIADPI_PID" ]]; then kill -KILL "$CIADPI_PID" 2>/dev/null || true; fi

  # Restore DNS
  if [[ "$USED_RESOLVECTL" == "1" ]]; then
    resolvectl revert "$WAN_DEV" 2>/dev/null || true
    resolvectl revert "$TUN_IFACE" 2>/dev/null || true
  elif [[ -n "$RESOLV_BACKUP" && -f "$RESOLV_BACKUP" ]]; then
    cat "$RESOLV_BACKUP" > /etc/resolv.conf 2>/dev/null || true
    rm -f "$RESOLV_BACKUP" 2>/dev/null || true
  fi

  # Remove firewall rules (iptables or nftables)
  if [[ "$FW_BACKEND" == "iptables" ]]; then
    iptables -t nat -D OUTPUT -d "$FAKE_DNS_IP" -p udp --dport 53 -j DNAT --to-destination "127.0.0.1:$DOH_PORT" 2>/dev/null || true
    iptables -t nat -D OUTPUT -d "$FAKE_DNS_IP" -p tcp --dport 53 -j DNAT --to-destination "127.0.0.1:$DOH_PORT" 2>/dev/null || true
    iptables -D OUTPUT -o "$TUN_IFACE" -p udp --dport 443 -j DROP 2>/dev/null || true
  elif [[ "$FW_BACKEND" == "nft" ]]; then
    nft delete table ip goodtunnel_nat 2>/dev/null || true
    nft delete table ip goodtunnel_filter 2>/dev/null || true
  fi

  # Remove routes and policy rules
  ip route del 0.0.0.0/1 dev "$TUN_IFACE" 2>/dev/null || true
  ip route del 128.0.0.0/1 dev "$TUN_IFACE" 2>/dev/null || true
  if [[ -n "$DOH_IP" && -n "$WAN_GW" ]]; then
    ip route del "$DOH_IP/32" via "$WAN_GW" dev "$WAN_DEV" 2>/dev/null || true
  fi
  ip rule del pref 90 2>/dev/null || true
  ip rule del pref 95 2>/dev/null || true
  ip rule del pref 100 2>/dev/null || true
  ip rule del pref 105 2>/dev/null || true
  ip route flush table "$ROUTE_TABLE" 2>/dev/null || true

  # Restore sysctl
  sysctl -qw "net.ipv4.conf.all.route_localnet=$PREV_ROUTE_LOCALNET" 2>/dev/null || true

  # Delete TUN interface
  ip link delete "$TUN_IFACE" 2>/dev/null || true
}

trap cleanup EXIT INT TERM HUP

# Prepare readable runtime logs for bug report collection
: > "$CIADPI_LOG" 2>/dev/null || true
: > "$HEV_LOG" 2>/dev/null || true
chmod 644 "$CIADPI_LOG" "$HEV_LOG" 2>/dev/null || true

# Ensure clean slate before starting
ip link delete "$TUN_IFACE" 2>/dev/null || true

# Start ciadpi bound to physical WAN IP to prevent routing loop
"$CIADPI_BIN" -I "$WAN_IP" "${CIADPI_ARGS[@]}" >>"$CIADPI_LOG" 2>&1 &
CIADPI_PID=$!

# Start hev-socks5-tunnel (creates gtun0)
"$HEV_BIN" "$HEV_CONFIG" >>"$HEV_LOG" 2>&1 &
HEV_PID=$!

# Wait for gtun0 to appear (up to 5s)
for _ in $(seq 1 50); do
  if ip link show "$TUN_IFACE" >/dev/null 2>&1; then
    break
  fi
  if ! kill -0 "$HEV_PID" 2>/dev/null; then
    LAST_HEV="$(tail -n 3 "$HEV_LOG" 2>/dev/null | tr '\n' ' ' || true)"
    echo "ERROR: hev-socks5-tunnel erken kapandi. ${LAST_HEV}"
    exit 1
  fi
  sleep 0.1
done

if ! ip link show "$TUN_IFACE" >/dev/null 2>&1; then
  echo "ERROR: $TUN_IFACE arayuzu olusturulamadi (/dev/net/tun gerekli)."
  exit 1
fi

ip link set "$TUN_IFACE" up
sysctl -qw net.ipv4.conf.all.route_localnet=1

# Policy routing table for bypassed traffic (ciadpi, hev-socks5-tunnel, WAN IP)
ip route flush table "$ROUTE_TABLE" 2>/dev/null || true
if [[ -n "$WAN_GW" ]]; then
  ip route add default via "$WAN_GW" dev "$WAN_DEV" table "$ROUTE_TABLE"
else
  ip route add default dev "$WAN_DEV" table "$ROUTE_TABLE"
fi

# Rules: bypass loopback, local LAN, fwmark 0x168 (hev), and ciadpi source WAN IP
ip rule add pref 90 to 127.0.0.0/8 lookup main
ip rule add pref 95 to 192.168.0.0/16 lookup main
ip rule add pref 100 fwmark "$TUN_MARK" lookup "$ROUTE_TABLE"
ip rule add pref 105 from "$WAN_IP/32" lookup "$ROUTE_TABLE"

# Route DoH bootstrap IP directly via physical gateway
if [[ -n "$DOH_IP" && -n "$WAN_GW" ]]; then
  ip route replace "$DOH_IP/32" via "$WAN_GW" dev "$WAN_DEV"
fi

# Capture all IPv4 traffic via two /1 routes (preserves original default route)
ip route replace 0.0.0.0/1 dev "$TUN_IFACE"
ip route replace 128.0.0.0/1 dev "$TUN_IFACE"

# Redirect fake DNS IP to local DoH UDP proxy (+ optional QUIC drop)
if command -v iptables >/dev/null 2>&1; then
  FW_BACKEND="iptables"
  iptables -t nat -I OUTPUT 1 -d "$FAKE_DNS_IP" -p udp --dport 53 -j DNAT --to-destination "127.0.0.1:$DOH_PORT"
  iptables -t nat -I OUTPUT 1 -d "$FAKE_DNS_IP" -p tcp --dport 53 -j DNAT --to-destination "127.0.0.1:$DOH_PORT"
  if [[ "$DROP_QUIC" == "1" ]]; then
    iptables -I OUTPUT 1 -o "$TUN_IFACE" -p udp --dport 443 -j DROP
  fi
elif command -v nft >/dev/null 2>&1; then
  FW_BACKEND="nft"
  nft delete table ip goodtunnel_nat 2>/dev/null || true
  nft -f - <<EOF
table ip goodtunnel_nat {
  chain output {
    type nat hook output priority -100; policy accept;
    ip daddr $FAKE_DNS_IP udp dport 53 dnat to 127.0.0.1:$DOH_PORT
    ip daddr $FAKE_DNS_IP tcp dport 53 dnat to 127.0.0.1:$DOH_PORT
  }
}
EOF
  if [[ "$DROP_QUIC" == "1" ]]; then
    nft delete table ip goodtunnel_filter 2>/dev/null || true
    nft -f - <<EOF
table ip goodtunnel_filter {
  chain output {
    type filter hook output priority 0; policy accept;
    oifname "$TUN_IFACE" udp dport 443 drop
  }
}
EOF
  fi
else
  echo "ERROR: Ne iptables ne de nft (nftables) bulunamadi."
  exit 1
fi

# Configure system DNS to fake DNS IP
if command -v resolvectl >/dev/null 2>&1 && systemctl is-active --quiet systemd-resolved 2>/dev/null; then
  resolvectl dns "$TUN_IFACE" "$FAKE_DNS_IP" 2>/dev/null || true
  resolvectl domain "$TUN_IFACE" "~." 2>/dev/null || true
  USED_RESOLVECTL="1"
else
  RESOLV_BACKUP="$(mktemp /tmp/goodtunnel-resolv.XXXXXX)"
  cat /etc/resolv.conf > "$RESOLV_BACKUP"
  printf "nameserver %s\n" "$FAKE_DNS_IP" > /etc/resolv.conf
fi

# Signal Rust parent process that tunnel is up
echo "GOODTUNNEL_TUN_READY"

# Supervise children and parent PID
while true; do
  if ! kill -0 "$CIADPI_PID" 2>/dev/null; then
    LAST_CIADPI="$(tail -n 3 "$CIADPI_LOG" 2>/dev/null | tr '\n' ' ' || true)"
    echo "ERROR: ciadpi sureci beklenmedik sekilde sonlandi. ${LAST_CIADPI}"
    exit 1
  fi
  if ! kill -0 "$HEV_PID" 2>/dev/null; then
    LAST_HEV="$(tail -n 3 "$HEV_LOG" 2>/dev/null | tr '\n' ' ' || true)"
    echo "ERROR: hev-socks5-tunnel sureci beklenmedik sekilde sonlandi. ${LAST_HEV}"
    exit 1
  fi
  if [[ -n "$PARENT_PID" ]] && ! kill -0 "$PARENT_PID" 2>/dev/null; then
    exit 0
  fi
  sleep 1
done
