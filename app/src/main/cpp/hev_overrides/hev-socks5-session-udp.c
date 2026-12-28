/*
 ============================================================================
 Name        : hev-socks5-session-udp.c
 Author      : hev <r@hev.cc>
 Copyright   : Copyright (c) 2017 - 2023 hev
 Description : Socks5 Session UDP (GoodTunnel Zero-Hop Direct UDP Engine)
 ============================================================================
 */

#include <arpa/inet.h>
#include <errno.h>
#include <netinet/in.h>
#include <stdint.h>
#include <string.h>
#include <sys/socket.h>
#include <unistd.h>

#include <lwip/ip_addr.h>
#include <lwip/pbuf.h>
#include <lwip/udp.h>

#include <hev-task.h>
#include <hev-task-io.h>
#include <hev-task-io-socket.h>
#include <hev-task-mutex.h>
#include <hev-memory-allocator.h>
#include <hev-socks5-udp.h>
#include <hev-socks5-misc.h>

#include "hev-utils.h"
#include "hev-config.h"
#include "hev-logger.h"
#include "hev-tunnel.h"
#include "hev-compiler.h"
#include "hev-config-const.h"
#include "hev-socks5-tunnel.h"

#include "hev-socks5-session-udp.h"

#define GT_DIRECT_UDP_BUF_SIZE 4096
#define GT_DIRECT_UDP_RX_BATCH 32

extern volatile int goodtunnel_doh_port;
extern int goodtunnel_protect_fd (int fd);

typedef struct _HevSocks5UDPFrame HevSocks5UDPFrame;

struct _HevSocks5UDPFrame
{
    HevListNode node;
    struct pbuf *data;
    ip_addr_t dst_ip;
    uint16_t dst_port;
    int is_dns_doh;
};

static void
udp_recv_handler (void *arg, struct udp_pcb *pcb, struct pbuf *p,
                  const ip_addr_t *addr, u16_t port)
{
    HevSocks5SessionUDP *self = arg;
    HevSocks5UDPFrame *frame;
    int doh_port;

    (void)addr;
    (void)port;

    if (!p) {
        hev_socks5_session_terminate (HEV_SOCKS5_SESSION (self));
        return;
    }

    if (self->frames > UDP_POOL_SIZE) {
        pbuf_free (p);
        return;
    }

    /* Reassembled datagrams are chained, the payload must be contiguous. */
    if (p->next) {
        struct pbuf *q = pbuf_clone (PBUF_RAW, PBUF_RAM, p);
        pbuf_free (p);
        if (!q)
            return;
        p = q;
    }

    frame = hev_malloc (sizeof (HevSocks5UDPFrame));
    if (!frame) {
        pbuf_free (p);
        return;
    }

    doh_port = __atomic_load_n (&goodtunnel_doh_port, __ATOMIC_ACQUIRE);

    memset (&frame->node, 0, sizeof (frame->node));
    frame->data = p;
    frame->dst_ip = pcb->local_ip;
    frame->dst_port = pcb->local_port;
    frame->is_dns_doh =
        (pcb->local_port == 53 && doh_port > 0 && doh_port <= 65535) ? 1 : 0;

    self->frames++;
    hev_list_add_tail (&self->frame_list, &frame->node);
    hev_task_wakeup (self->data.task);
}

static void
gt_pop_frame (HevSocks5SessionUDP *self, HevSocks5UDPFrame *frame)
{
    struct pbuf *buf = frame->data;

    hev_list_del (&self->frame_list, &frame->node);
    hev_free (frame);
    pbuf_free (buf);
    self->frames--;
}

static int
direct_udp_fwd_f (HevSocks5SessionUDP *self, int fd, int is_v6)
{
    int sent_any = 0;

    while (self->frames > 0) {
        HevListNode *node = hev_list_first (&self->frame_list);
        HevSocks5UDPFrame *frame =
            container_of (node, HevSocks5UDPFrame, node);
        struct pbuf *buf = frame->data;
        struct sockaddr_storage dst;
        socklen_t dst_len = 0;
        int cur_doh = __atomic_load_n (&goodtunnel_doh_port, __ATOMIC_ACQUIRE);
        int send_to_doh =
            (frame->is_dns_doh && cur_doh > 0 && cur_doh <= 65535);
        ssize_t s;

        memset (&dst, 0, sizeof (dst));

        if (send_to_doh) {
            if (is_v6) {
                struct sockaddr_in6 *sin6 = (struct sockaddr_in6 *)&dst;
                sin6->sin6_family = AF_INET6;
                sin6->sin6_port = htons ((uint16_t)cur_doh);
                sin6->sin6_addr.s6_addr[10] = 0xff;
                sin6->sin6_addr.s6_addr[11] = 0xff;
                sin6->sin6_addr.s6_addr[12] = 127;
                sin6->sin6_addr.s6_addr[13] = 0;
                sin6->sin6_addr.s6_addr[14] = 0;
                sin6->sin6_addr.s6_addr[15] = 1;
                dst_len = sizeof (*sin6);
            } else {
                struct sockaddr_in *sin4 = (struct sockaddr_in *)&dst;
                sin4->sin_family = AF_INET;
                sin4->sin_port = htons ((uint16_t)cur_doh);
                sin4->sin_addr.s_addr = htonl (0x7f000001U);
                dst_len = sizeof (*sin4);
            }
        } else if (IP_IS_V4 (&frame->dst_ip)) {
            uint32_t v4 = ip_2_ip4 (&frame->dst_ip)->addr;
            if (is_v6) {
                struct sockaddr_in6 *sin6 = (struct sockaddr_in6 *)&dst;
                sin6->sin6_family = AF_INET6;
                sin6->sin6_port = htons (frame->dst_port);
                sin6->sin6_addr.s6_addr[10] = 0xff;
                sin6->sin6_addr.s6_addr[11] = 0xff;
                memcpy (&sin6->sin6_addr.s6_addr[12], &v4, 4);
                dst_len = sizeof (*sin6);
            } else {
                struct sockaddr_in *sin4 = (struct sockaddr_in *)&dst;
                sin4->sin_family = AF_INET;
                sin4->sin_port = htons (frame->dst_port);
                sin4->sin_addr.s_addr = v4;
                dst_len = sizeof (*sin4);
            }
        } else if (IP_IS_V6 (&frame->dst_ip)) {
            if (!is_v6) {
                gt_pop_frame (self, frame);
                continue;
            } else {
                struct sockaddr_in6 *sin6 = (struct sockaddr_in6 *)&dst;
                sin6->sin6_family = AF_INET6;
                sin6->sin6_port = htons (frame->dst_port);
                memcpy (sin6->sin6_addr.s6_addr,
                        ip_2_ip6 (&frame->dst_ip)->addr, 16);
                dst_len = sizeof (*sin6);
            }
        } else {
            gt_pop_frame (self, frame);
            continue;
        }

        s = sendto (fd, buf->payload, buf->len, MSG_DONTWAIT,
                    (struct sockaddr *)&dst, dst_len);
        if (s < 0) {
            if (errno == EAGAIN || errno == EWOULDBLOCK)
                break;
            if (errno == EINTR)
                continue;
            /* Transient per-packet errors: drop only this datagram. */
            if (errno == EMSGSIZE || errno == ENETUNREACH ||
                errno == EHOSTUNREACH || errno == ECONNREFUSED ||
                errno == EACCES || errno == EINVAL) {
                gt_pop_frame (self, frame);
                continue;
            }
            gt_pop_frame (self, frame);
            continue;
        }

        gt_pop_frame (self, frame);
        sent_any = 1;
    }

    return sent_any;
}

static int
direct_udp_fwd_b (HevSocks5SessionUDP *self, int fd, unsigned char *rxbuf,
                  int *done)
{
    int recv_any = 0;
    int i;

    for (i = 0; i < GT_DIRECT_UDP_RX_BATCH; i++) {
        struct sockaddr_storage src;
        socklen_t srclen = sizeof (src);
        ip_addr_t saddr;
        uint16_t port = 0;
        int doh_redirected = 0;
        int cur_doh;
        struct pbuf *b;
        ssize_t r;

        r = recvfrom (fd, rxbuf, GT_DIRECT_UDP_BUF_SIZE, MSG_DONTWAIT,
                      (struct sockaddr *)&src, &srclen);
        if (r < 0) {
            if (errno == EAGAIN || errno == EWOULDBLOCK)
                break;
            if (errno == EINTR || errno == ECONNREFUSED ||
                errno == EHOSTUNREACH || errno == ENETUNREACH)
                continue;
            *done = 1;
            break;
        }
        if (r == 0)
            continue;

        memset (&saddr, 0, sizeof (saddr));
        if (src.ss_family == AF_INET) {
            const struct sockaddr_in *sin4 = (const struct sockaddr_in *)&src;
            IP_SET_TYPE_VAL (saddr, IPADDR_TYPE_V4);
            ip_2_ip4 (&saddr)->addr = sin4->sin_addr.s_addr;
            port = ntohs (sin4->sin_port);
        } else if (src.ss_family == AF_INET6) {
            const struct sockaddr_in6 *sin6 = (const struct sockaddr_in6 *)&src;
            if (IN6_IS_ADDR_V4MAPPED (&sin6->sin6_addr)) {
                IP_SET_TYPE_VAL (saddr, IPADDR_TYPE_V4);
                memcpy (&ip_2_ip4 (&saddr)->addr,
                        &sin6->sin6_addr.s6_addr[12], 4);
            } else {
                IP_SET_TYPE_VAL (saddr, IPADDR_TYPE_V6);
                memcpy (ip_2_ip6 (&saddr)->addr, sin6->sin6_addr.s6_addr, 16);
                ip6_addr_clear_zone (ip_2_ip6 (&saddr));
            }
            port = ntohs (sin6->sin6_port);
        } else {
            continue;
        }

        cur_doh = __atomic_load_n (&goodtunnel_doh_port, __ATOMIC_ACQUIRE);
        if (cur_doh > 0 && port == (uint16_t)cur_doh &&
            IP_IS_V4 (&saddr) &&
            ip_2_ip4 (&saddr)->addr == htonl (0x7f000001U)) {
            doh_redirected = 1;
        }

        b = pbuf_alloc (PBUF_TRANSPORT, (u16_t)r, PBUF_RAM);
        if (!b)
            break;
        memcpy (b->payload, rxbuf, (size_t)r);

        hev_task_mutex_lock (self->mutex);
        if (self->pcb) {
            if (doh_redirected && self->pcb->local_port == 53) {
                saddr = self->pcb->local_ip;
                port = self->pcb->local_port;
            }
            (void)udp_sendfrom (self->pcb, b, &saddr, port);
        }
        hev_task_mutex_unlock (self->mutex);

        pbuf_free (b);
        recv_any = 1;
    }

    return recv_any;
}

void
hev_direct_udp_session_run (HevSocks5SessionUDP *self)
{
    HevTask *task = hev_task_self ();
    unsigned char *rxbuf = NULL;
    int buf_sz;
    int is_v6 = 0;
    int released = 0;
    int fd = -1;

    if (!hev_socks5_get_timeout (HEV_SOCKS5 (self)))
        return;

    fd = socket (AF_INET6, SOCK_DGRAM | SOCK_NONBLOCK | SOCK_CLOEXEC, 0);
    if (fd >= 0) {
        int no = 0;
        if (setsockopt (fd, IPPROTO_IPV6, IPV6_V6ONLY, &no, sizeof (no)) != 0) {
            close (fd);
            fd = -1;
        } else {
            is_v6 = 1;
        }
    }
    if (fd < 0) {
        fd = socket (AF_INET, SOCK_DGRAM | SOCK_NONBLOCK | SOCK_CLOEXEC, 0);
        is_v6 = 0;
    }
    if (fd < 0) {
        LOG_D ("%p direct udp socket failed", self);
        return;
    }

    buf_sz = hev_config_get_misc_udp_recv_buffer_size ();
    if (buf_sz < 65536)
        buf_sz = 524288;
    (void)setsockopt (fd, SOL_SOCKET, SO_RCVBUF, &buf_sz, sizeof (buf_sz));
    (void)setsockopt (fd, SOL_SOCKET, SO_SNDBUF, &buf_sz, sizeof (buf_sz));

#ifdef IP_PMTUDISC_DONT
    {
        int pmtu = IP_PMTUDISC_DONT;
        (void)setsockopt (fd, IPPROTO_IP, IP_MTU_DISCOVER, &pmtu, sizeof (pmtu));
    }
#endif
#ifdef IPV6_PMTUDISC_DONT
    if (is_v6) {
        int pmtu6 = IPV6_PMTUDISC_DONT;
        (void)setsockopt (fd, IPPROTO_IPV6, IPV6_MTU_DISCOVER, &pmtu6,
                          sizeof (pmtu6));
    }
#endif

    if (goodtunnel_protect_fd (fd) < 0) {
        LOG_D ("%p direct udp protect failed", self);
        close (fd);
        return;
    }

    rxbuf = hev_malloc (GT_DIRECT_UDP_BUF_SIZE);
    if (!rxbuf) {
        close (fd);
        return;
    }

    hev_task_add_fd (task, fd, POLLIN);

    for (;;) {
        int sent_any;
        int recv_any;
        int done = 0;

        if (!hev_socks5_get_timeout (HEV_SOCKS5 (self)))
            break;

        sent_any = direct_udp_fwd_f (self, fd, is_v6);
        recv_any = direct_udp_fwd_b (self, fd, rxbuf, &done);

        if (done)
            break;

        if (sent_any || recv_any) {
            released = 0;
            hev_socks5_tunnel_update_session (
                hev_socks5_session_get_node (HEV_SOCKS5_SESSION (self)));
            hev_task_yield (HEV_TASK_YIELD);
        } else {
            released =
                hev_socks5_session_idle_wait (HEV_SOCKS5_SESSION (self),
                                              released);
            if (released < 0)
                break;
        }
    }

    hev_free (rxbuf);
    hev_task_del_fd (task, fd);
    close (fd);
}

HevSocks5SessionUDP *
hev_socks5_session_udp_new (struct udp_pcb *pcb, HevTaskMutex *mutex)
{
    HevSocks5SessionUDP *self;
    int res;

    self = hev_malloc0 (sizeof (HevSocks5SessionUDP));
    if (!self)
        return NULL;

    res = hev_socks5_session_udp_construct (self, pcb, mutex);
    if (res < 0) {
        hev_free (self);
        return NULL;
    }

    LOG_D ("%p socks5 session udp new", self);

    return self;
}

static void
hev_socks5_session_udp_splice (HevSocks5Session *base)
{
    hev_direct_udp_session_run (HEV_SOCKS5_SESSION_UDP (base));
}

static HevTask *
hev_socks5_session_udp_get_task (HevSocks5Session *base)
{
    HevSocks5SessionUDP *self = HEV_SOCKS5_SESSION_UDP (base);

    return self->data.task;
}

static void
hev_socks5_session_udp_set_task (HevSocks5Session *base, HevTask *task)
{
    HevSocks5SessionUDP *self = HEV_SOCKS5_SESSION_UDP (base);

    self->data.task = task;
}

static HevListNode *
hev_socks5_session_udp_get_node (HevSocks5Session *base)
{
    HevSocks5SessionUDP *self = HEV_SOCKS5_SESSION_UDP (base);

    return &self->data.node;
}

int
hev_socks5_session_udp_construct (HevSocks5SessionUDP *self,
                                  struct udp_pcb *pcb, HevTaskMutex *mutex)
{
    int res;

    res = hev_socks5_client_udp_construct (&self->base,
                                           HEV_SOCKS5_TYPE_UDP_IN_UDP);
    if (res < 0)
        return -1;

    LOG_D ("%p socks5 session udp construct", self);

    HEV_OBJECT (self)->klass = HEV_SOCKS5_SESSION_UDP_TYPE;

    udp_recv (pcb, udp_recv_handler, self);

    self->pcb = pcb;
    self->mutex = mutex;
    self->data.self = self;

    {
        int timeout = hev_config_get_misc_udp_read_write_timeout ();
        if (timeout <= 0)
            timeout = 60000;
        hev_socks5_set_timeout (HEV_SOCKS5 (self), timeout);
    }

    return 0;
}

void
hev_socks5_session_udp_destruct (HevObject *base)
{
    HevSocks5SessionUDP *self = HEV_SOCKS5_SESSION_UDP (base);
    HevListNode *node;

    LOG_D ("%p socks5 session udp destruct", self);

    node = hev_list_first (&self->frame_list);
    while (node) {
        HevSocks5UDPFrame *frame;

        frame = container_of (node, HevSocks5UDPFrame, node);
        node = hev_list_node_next (node);
        pbuf_free (frame->data);
        hev_free (frame);
    }

    hev_task_mutex_lock (self->mutex);
    if (self->pcb) {
        udp_recv (self->pcb, NULL, NULL);
        udp_remove (self->pcb);
    }
    hev_task_mutex_unlock (self->mutex);

    HEV_SOCKS5_CLIENT_UDP_TYPE->destruct (base);
}

static void *
hev_socks5_session_udp_iface (HevObject *base, void *type)
{
    if (type == HEV_SOCKS5_SESSION_TYPE) {
        HevSocks5SessionUDPClass *klass = HEV_OBJECT_GET_CLASS (base);
        return &klass->session;
    }

    return HEV_SOCKS5_CLIENT_UDP_TYPE->iface (base, type);
}

HevObjectClass *
hev_socks5_session_udp_class (void)
{
    static HevSocks5SessionUDPClass klass;
    HevSocks5SessionUDPClass *kptr = &klass;
    HevObjectClass *okptr = HEV_OBJECT_CLASS (kptr);

    if (!okptr->name) {
        HevSocks5Class *skptr;
        HevSocks5SessionIface *siptr;
        void *ptr;

        ptr = HEV_SOCKS5_CLIENT_UDP_TYPE;
        memcpy (kptr, ptr, sizeof (HevSocks5ClientUDPClass));

        okptr->name = "HevSocks5SessionUDP";
        okptr->destruct = hev_socks5_session_udp_destruct;
        okptr->iface = hev_socks5_session_udp_iface;

        skptr = HEV_SOCKS5_CLASS (kptr);
        skptr->binder = hev_socks5_session_bind;

        siptr = &kptr->session;
        siptr->splicer = hev_socks5_session_udp_splice;
        siptr->get_task = hev_socks5_session_udp_get_task;
        siptr->set_task = hev_socks5_session_udp_set_task;
        siptr->get_node = hev_socks5_session_udp_get_node;
    }

    return okptr;
}
