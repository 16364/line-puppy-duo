"""Run the GitHub OAuth device flow with connection-level retries.

github.com resolves to a mix of addresses on this network. Some of them
accept a TCP connection and are then reset during or right after the TLS
handshake, and a POST to github.com is reset more often than a GET. The
retry therefore starts from scratch every time: a new address, a new
connection, a new request.

The script prints the one-time code, waits for the user to authorise it in
the browser, and then exchanges the device code for a token.
"""
import http.client
import json
import os
import socket
import ssl
import sys
import time
import urllib.parse

# The public client id of the GitHub CLI's OAuth application.
CLIENT_ID = "Iv1.b507a08c87ecfe98"
SCOPE = "repo workflow"

HOST = "github.com"
LOGIN_PATH = "/login/device/code"
TOKEN_PATH = "/login/oauth/access_token"


def candidate_addresses():
    """Every address we might be able to reach github.com on."""
    addresses = []
    # The address that was observed to complete a TLS handshake comes first:
    # the resolver hands out a rotating set and most of them are reset.
    for addr in ("20.247.166.64",):
        addresses.append(addr)
    try:
        for info in socket.getaddrinfo(HOST, None, socket.AF_INET, socket.SOCK_STREAM):
            addr = info[4][0]
            if addr not in addresses:
                addresses.append(addr)
    except socket.gaierror:
        pass
    # Known github.com front ends.
    for addr in (
        "20.27.177.113",
        "20.205.243.168",
        "20.6.7.17",
        "140.82.112.4",
        "140.82.113.4",
        "140.82.114.4",
        "140.82.116.4",
        "140.82.121.4",
    ):
        if addr not in addresses:
            addresses.append(addr)
    return addresses


def post(path, form, attempts=14):
    """POST a form and return the decoded JSON, retrying on resets."""
    body = urllib.parse.urlencode(form).encode()
    headers = {
        "Accept": "application/json",
        "Content-Type": "application/x-www-form-urlencoded",
        "Content-Length": str(len(body)),
        "User-Agent": "GitHub CLI",
    }
    last = "no attempt made"
    for attempt in range(attempts):
        for addr in candidate_addresses():
            try:
                raw = socket.create_connection((addr, 443), timeout=4)
            except OSError:
                continue
            try:
                context = ssl.create_default_context()
                with context.wrap_socket(raw, server_hostname=HOST) as tls:
                    request_head = (
                        f"POST {path} HTTP/1.1\r\n"
                        f"Host: {HOST}\r\n"
                        + "".join(f"{k}: {v}\r\n" for k, v in headers.items())
                        + "\r\n"
                    )
                    tls.sendall(request_head.encode("utf-8"))
                    tls.sendall(body)
                    chunks = []
                    while True:
                        data = tls.recv(65536)
                        if not data:
                            break
                        chunks.append(data)
                        if b"\r\n\r\n" in b"".join(chunks) and len(b"".join(chunks)) > 100:
                            break
                    raw_response = b"".join(chunks).decode("utf-8", "replace")
                    _, _, payload = raw_response.partition("\r\n\r\n")
                    try:
                        return json.loads(payload)
                    except json.JSONDecodeError:
                        last = f"unparsable reply from {addr}: {payload[:120]!r}"
            except Exception as exc:  # noqa: BLE001 - the network is unreliable
                last = f"{addr}: {type(exc).__name__}: {exc}"
                continue
            finally:
                try:
                    raw.close()
                except OSError:
                    pass
        print(f"    attempt {attempt + 1} failed ({last}); retrying", flush=True)
        time.sleep(1.5)
    raise SystemExit(f"could not reach {HOST}: {last}")


def main():
    print("requesting a device code...", flush=True)
    device = post(
        LOGIN_PATH,
        {"client_id": CLIENT_ID, "scope": SCOPE},
    )
    if "device_code" not in device:
        raise SystemExit(f"device code request failed: {device}")
    device_code = device["device_code"]
    user_code = device["user_code"]
    verify = device.get("verification_uri", "https://github.com/login/device")
    print()
    print(f"  Open: {verify}")
    print(f"  Code: {user_code}")
    print()
    print("waiting for the authorisation (press Ctrl+C to abort)...", flush=True)

    interval = int(device.get("interval", 5))
    deadline = time.time() + int(device.get("expires_in", 900))
    while time.time() < deadline:
        time.sleep(interval)
        result = post(
            TOKEN_PATH,
            {
                "client_id": CLIENT_ID,
                "device_code": device_code,
                "grant_type": "urn:ietf:params:oauth:grant-type:device_code",
            },
        )
        if "access_token" in result:
            token = result["access_token"]
            print("authorised.", flush=True)
            out = os.path.expanduser("~/.gh_device_token")
            with open(out, "w", encoding="utf-8") as handle:
                handle.write(token)
            print(f"token written to {out}", flush=True)
            print("scopes:", result.get("scope", ""))
            return 0
        error = result.get("error")
        if error in ("authorization_pending", "slow_down"):
            continue
        raise SystemExit(f"token exchange failed: {result}")
    raise SystemExit("the device code expired before it was authorised")


if __name__ == "__main__":
    sys.exit(main())
