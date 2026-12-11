# Alojar el servidor de TodoList en Synology

[English](SYNOLOGY.md) | [Volver al README](README.es.md)

El servidor es un único script de Python 3 sin dependencias (`server/server.py`). En un Synology (DSM 7.2+) se ejecuta en Container Manager con la imagen oficial `python:3-alpine`. Cubre tres variantes: sin autenticación, HTTP Basic y token Bearer.

## 1. Preparación común

Por SSH como administrador (o File Station):

```bash
mkdir -p /volume1/docker/todolist/data
cd /volume1/docker/todolist
wget -O server.py https://raw.githubusercontent.com/iecxiv/todolist/main/server/server.py
```

Crea `docker-compose.yml`:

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

Crea el proyecto en Container Manager > Proyecto > Crear, apuntando a `/volume1/docker/todolist`. El archivo `.env` define el modo de autenticación (ver abajo); debe existir aunque esté vacío. Los datos están en `data/data.json`, así que basta con copiar esa carpeta para la copia de seguridad.

## 2. Variante A: sin autenticación

`.env` vacío:

```bash
: > .env
```

El acceso queda abierto a cualquiera que alcance el puerto 8787. Úsalo solo en una red de confianza. Prueba:

```bash
curl http://IP_NAS:8787/health
curl http://IP_NAS:8787/api/state
```

En la app, usa la URL `http://IP_NAS:8787` y deja la autenticación desactivada.

## 3. Variante B: HTTP Basic

`.env`:

```
BASIC_USER=todolist
BASIC_PASS=TU_CONTRASEÑA
```

Prueba:

```bash
curl -u todolist:TU_CONTRASEÑA http://IP_NAS:8787/api/state
```

En la app activa la autenticación básica e introduce el mismo usuario y contraseña.

## 4. Variante C: token Bearer

Genera un token y guárdalo en `.env`:

```bash
printf 'TOKEN=%s\n' "$(openssl rand -hex 32)" > .env
```

Prueba:

```bash
curl -H "Authorization: Bearer TU_TOKEN" http://IP_NAS:8787/api/state
```

En la app añade una cabecera personalizada: nombre `Authorization`, valor `Bearer TU_TOKEN`. Si defines varios métodos en `.env`, basta con que se cumpla uno. `/health` nunca exige autenticación.

## 5. Aplicar cambios y usar HTTPS

Tras editar `.env`, reconstruye el proyecto en Container Manager (Proyecto > Acción > Construir) o ejecuta `docker compose up -d --force-recreate` en la carpeta del proyecto.

Basic y Bearer envían las credenciales en claro por HTTP. Fuera de tu LAN usa HTTPS: en DSM ve a Panel de control > Portal de inicio de sesión > Avanzado > Proxy inverso, crea una regla desde `HTTPS:443` con tu nombre de host hacia `HTTP:localhost:8787` y asigna un certificado Let's Encrypt (Panel de control > Seguridad > Certificado). Después usa en la app `https://tu-host`. Android rechaza certificados autofirmados salvo que instales la CA en el dispositivo.
