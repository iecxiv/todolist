# Alojar el servidor de TodoList en Proxmox

[English](PROXMOX.md) | [Volver al README](README.es.md)

El servidor es un único script de Python 3 sin dependencias (`server/server.py`). En Proxmox VE funciona bien en un pequeño contenedor LXC Debian gestionado por systemd, usando el archivo de unidad incluido en el repositorio. Cubre tres variantes: sin autenticación, HTTP Basic y token Bearer.

## 1. Crear el contenedor e instalar el servidor

Crea un CT Debian sin privilegios en la interfaz web de Proxmox (por ejemplo ID 201, 256 MB de RAM, 2 GB de disco, IP estática o reserva DHCP), inícialo y abre su consola:

```bash
apt update && apt install -y python3 wget openssl curl
useradd -r -s /usr/sbin/nologin todolist
mkdir -p /opt/iecxiv-todolist
BASE=https://raw.githubusercontent.com/iecxiv/todolist/main/server
wget -O /opt/iecxiv-todolist/server.py $BASE/server.py
wget -O /etc/systemd/system/iecxiv-todolist.service $BASE/iecxiv-todolist.service
```

La unidad guarda los datos en `/var/lib/iecxiv-todolist/data.json` (`StateDirectory`). En lugar de editar el archivo de unidad, define la autenticación en un override:

```bash
systemctl edit iecxiv-todolist
```

## 2. Variante A: sin autenticación

Guarda un override vacío (o ninguno) e inicia el servicio:

```bash
systemctl daemon-reload
systemctl enable --now iecxiv-todolist
curl http://IP_CT:8787/health
curl http://IP_CT:8787/api/state
```

El acceso queda abierto a cualquiera que alcance el puerto 8787. Úsalo solo en una red de confianza. En la app usa la URL `http://IP_CT:8787` y deja la autenticación desactivada.

## 3. Variante B: HTTP Basic

En el editor del override:

```ini
[Service]
Environment=BASIC_USER=todolist
Environment=BASIC_PASS=TU_CONTRASEÑA
```

Después:

```bash
systemctl daemon-reload
systemctl enable --now iecxiv-todolist
curl -u todolist:TU_CONTRASEÑA http://IP_CT:8787/api/state
```

En la app activa la autenticación básica e introduce el mismo usuario y contraseña.

## 4. Variante C: token Bearer

Genera un token con `openssl rand -hex 32` y ponlo en el override:

```ini
[Service]
Environment=TOKEN=TU_TOKEN
```

Después:

```bash
systemctl daemon-reload
systemctl enable --now iecxiv-todolist
curl -H "Authorization: Bearer TU_TOKEN" http://IP_CT:8787/api/state
```

En la app añade una cabecera personalizada: nombre `Authorization`, valor `Bearer TU_TOKEN`. Si defines varios métodos, basta con que se cumpla uno. `/health` nunca exige autenticación.

## 5. Operación y HTTPS

Tras cambiar el override, ejecuta `systemctl daemon-reload && systemctl restart iecxiv-todolist`. Logs: `journalctl -u iecxiv-todolist -f`. Haz copia de `/var/lib/iecxiv-todolist/data.json` (o incluye el CT en tu tarea de copias de Proxmox).

Basic y Bearer envían las credenciales en claro por HTTP. Fuera de tu LAN usa HTTPS con un proxy inverso delante del CT. Un Caddy mínimo (en el mismo CT o en otro):

```
lista.tudominio.es {
    reverse_proxy IP_CT:8787
}
```

Después usa en la app `https://lista.tudominio.es`. Android rechaza certificados autofirmados salvo que instales la CA en el dispositivo. No expongas el puerto 8787 directamente a Internet.
