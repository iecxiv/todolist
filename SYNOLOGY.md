# Hosting the TodoList server on Synology

[Español](SYNOLOGY.es.md) | [Back to README](README.md)

The server is a single dependency-free Python 3 script (`server/server.py`). On a Synology (DSM 7.2+) it runs in Container Manager using the official `python:3-alpine` image. Three variants are covered: no authentication, HTTP Basic and Bearer token.

## 1. Common setup

Via SSH as an administrator (or File Station):

```bash
mkdir -p /volume1/docker/todolist/data
cd /volume1/docker/todolist
wget -O server.py https://raw.githubusercontent.com/iecxiv/todolist/main/server/server.py
```

Create `docker-compose.yml`:

```yaml
services:
  todolist:
    image: python:3-alpine
    container_name: todolist-server
    restart: unless-stopped
    command: python /app/server.py
    ports:
      - "8787:8787"
    env_file: .env
    environment:
      PORT: "8787"
      DATA_FILE: /data/data.json
    volumes:
      - ./server.py:/app/server.py:ro
      - ./data:/data
```

Create the project in Container Manager > Project > Create, pointing to `/volume1/docker/todolist`. The `.env` file selects the authentication mode (see below); it must exist even if empty. The data lives in `data/data.json`, so backing up that folder is enough.

## 2. Variant A: no authentication

Empty `.env`:

```bash
: > .env
```

Access is open to anyone who can reach port 8787. Use it only on a trusted network. Test:

```bash
curl http://NAS_IP:8787/health
curl http://NAS_IP:8787/api/state
```

In the app, set the URL to `http://NAS_IP:8787` and leave authentication disabled.

## 3. Variant B: HTTP Basic

`.env`:

```
BASIC_USER=todolist
BASIC_PASS=YOUR_PASSWORD
```

Test:

```bash
curl -u todolist:YOUR_PASSWORD http://NAS_IP:8787/api/state
```

In the app, enable basic authentication and enter the same user and password.

## 4. Variant C: Bearer token

Generate a token and put it in `.env`:

```bash
printf 'TOKEN=%s\n' "$(openssl rand -hex 32)" > .env
```

Test:

```bash
curl -H "Authorization: Bearer YOUR_TOKEN" http://NAS_IP:8787/api/state
```

In the app, add a custom header: name `Authorization`, value `Bearer YOUR_TOKEN`. If several methods are set in `.env`, any one of them is enough. `/health` never requires authentication.

## 5. Apply changes and use HTTPS

After editing `.env`, rebuild the project in Container Manager (Project > Action > Build) or run `docker compose up -d --force-recreate` in the project folder.

Basic and Bearer send credentials in clear text over plain HTTP. Outside your LAN, use HTTPS: in DSM go to Control Panel > Login Portal > Advanced > Reverse Proxy, create a rule from `HTTPS:443` with your hostname to `HTTP:localhost:8787`, and assign a Let's Encrypt certificate (Control Panel > Security > Certificate). Then set the app URL to `https://your-hostname`. Android rejects self-signed certificates unless the CA is installed on the device.
