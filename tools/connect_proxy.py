"""
A tiny HTTP CONNECT proxy that resolves a host to a reachable IP.

On this network github.com resolves to a set of addresses, some of which
are unreachable. The proxy picks an address that accepts a TCP connection
and tunnels the TLS session through it, so the client still talks to the
real github.com (certificate, SNI and all).

Usage:
    python tools/connect_proxy.py [port]

Then point a client at it:
    set HTTPS_PROXY=http://127.0.0.1:8888
"""
import select
import socket
import sys
import threading

PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8888
BIND = "127.0.0.1"
FALLBACK_PORTS = (443, 80)


def resolve(host):
    """Return the candidate addresses for a host."""
    try:
        infos = socket.getaddrinfo(host, None, socket.AF_INET, socket.SOCK_STREAM)
    except socket.gaierror:
        return []
    seen = []
    for info in infos:
        addr = info[4][0]
        if addr not in seen:
            seen.append(addr)
    return seen


def connect_any(host, port):
    """Connect to the first address of `host` that accepts a connection."""
    for addr in resolve(host):
        try:
            sock = socket.create_connection((addr, port), timeout=12)
            return sock
        except OSError:
            continue
    # Some hosts only answer on one of the standard ports.
    for alt in FALLBACK_PORTS:
        if alt == port:
            continue
        try:
            sock = socket.create_connection((host, alt), timeout=12)
            return sock
        except OSError:
            continue
    raise OSError(f"no reachable address for {host}:{port}")


def pump(src, dst):
    try:
        while True:
            data = src.recv(65536)
            if not data:
                break
            dst.sendall(data)
    except OSError:
        pass
    finally:
        for sock in (src, dst):
            try:
                sock.shutdown(socket.SHUT_RDWR)
            except OSError:
                pass


def handle(client):
    try:
        request = b""
        while b"\r\n\r\n" not in request:
            chunk = client.recv(4096)
            if not chunk:
                return
            request += chunk
        head = request.split(b"\r\n", 1)[0].decode("latin-1")
        parts = head.split()
        if len(parts) < 2 or parts[0] != "CONNECT":
            client.sendall(b"HTTP/1.1 405 Method Not Allowed\r\n\r\n")
            return
        host, _, port_text = parts[1].rpartition(":")
        port = int(port_text or 443)
        try:
            upstream = connect_any(host, port)
        except OSError as exc:
            client.sendall(
                b"HTTP/1.1 502 Bad Gateway\r\n\r\n" + str(exc).encode()
            )
            return
        client.sendall(b"HTTP/1.1 200 Connection Established\r\n\r\n")
        socks = [client, upstream]
        while True:
            readable, _, errored = select.select(socks, [], socks, 60)
            if errored or not readable:
                break
            for sock in readable:
                other = socks[1] if sock is socks[0] else socks[0]
                try:
                    data = sock.recv(65536)
                except OSError:
                    return
                if not data:
                    return
                other.sendall(data)
    finally:
        try:
            client.close()
        except OSError:
            pass


def main():
    server = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    server.bind((BIND, PORT))
    server.listen(128)
    print(f"CONNECT proxy listening on {BIND}:{PORT}", flush=True)
    while True:
        client, _ = server.accept()
        threading.Thread(target=handle, args=(client,), daemon=True).start()


if __name__ == "__main__":
    main()
