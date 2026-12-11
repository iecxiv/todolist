# Hosting the TodoList server on Proxmox

[Español](PROXMOX.es.md) | [Back to README](README.md)

The server is a single dependency-free Python 3 script (`server/server.py`). On Proxmox VE it runs well in a small Debian LXC container managed by systemd, using the unit file shipped in the repository. Three variants are covered: no authentication, HTTP Basic and Bearer token.

## 1. Create the container and install the server

Create an unprivileged Debian CT in the Proxmox web UI (for example ID 201, 256 MB RAM, 2 GB disk, static IP or DHCP reservation), start it and open its console:

```bash
apt update && apt install -y python3 wget openssl curl
useradd -r -s /usr/sbin/nologin todolist
mkdir -p /opt/iecxiv-todolist
BASE=https://raw.githubusercontent.com/iecxiv/todolist/main/server
wget -O /opt/iecxiv-todolist/server.py $BASE/server.py
wget -O /etc/systemd/system/iecxiv-todolist.service $BASE/iecxiv-todolist.service
```

The unit stores data in `/var/lib/iecxiv-todolist/data.json` (`StateDirectory`). Rather than editing the unit file, set the authentication in a drop-in override:

```bash
systemctl edit iecxiv-todolist
```

## 2. Variant A: no authentication

Save an empty override (or none) and start the service:

```bash
systemctl daemon-reload
systemctl enable --now iecxiv-todolist
curl http://CT_IP:8787/health
curl http://CT_IP:8787/api/state
```

Access is open to anyone who can reach port 8787. Use it only on a trusted network. In the app, set the URL to `http://CT_IP:8787` and leave authentication disabled.

## 3. Variant B: HTTP Basic

In the override editor:

```ini
[Service]
Environment=BASIC_USER=todolist
Environment=BASIC_PASS=YOUR_PASSWORD
```

Then:

```bash
systemctl daemon-reload
systemctl enable --now iecxiv-todolist
curl -u todolist:YOUR_PASSWORD http://CT_IP:8787/api/state
```

In the app, enable basic authentication and enter the same user and password.

## 4. Variant C: Bearer token

Generate a token with `openssl rand -hex 32` and put it in the override:

```ini
[Service]
Environment=TOKEN=YOUR_TOKEN
```

Then:

```bash
systemctl daemon-reload
systemctl enable --now iecxiv-todolist
curl -H "Authorization: Bearer YOUR_TOKEN" http://CT_IP:8787/api/state
```

In the app, add a custom header: name `Authorization`, value `Bearer YOUR_TOKEN`. If several methods are set, any one of them is enough. `/health` never requires authentication.

## 5. Operations and HTTPS

After changing the override, run `systemctl daemon-reload && systemctl restart iecxiv-todolist`. Logs: `journalctl -u iecxiv-todolist -f`. Back up `/var/lib/iecxiv-todolist/data.json` (or include the CT in your Proxmox backup job).

Basic and Bearer send credentials in clear text over plain HTTP. Outside your LAN, use HTTPS with a reverse proxy in front of the CT. A minimal Caddy setup (installed in the same CT or in another one):

```
list.example.com {
    reverse_proxy CT_IP:8787
}
```

Then set the app URL to `https://list.example.com`. Android rejects self-signed certificates unless the CA is installed on the device. Do not expose port 8787 directly to the Internet.
