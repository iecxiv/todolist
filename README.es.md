# TodoList

[English](README.md) · [Español](README.es.md)

App nativa Android para una **lista de la compra compartida y más listas opcionales**, con los datos almacenados en un servidor HTTP autoalojado.

- Kotlin + Jetpack Compose (Material 3)
- `applicationId` / `namespace`: `iecxiv.todolist`
- `minSdk` 26 · `targetSdk` 34

## Características

- Varias listas en pestañas: añadir, quitar, **renombrar** y **reordenar**.
- Recuerda la última pestaña abierta y vuelve a ella al reabrir la app.
- Botón **+** inferior para añadir elementos (el panel queda abierto para añadir varios seguidos).
- Elementos con **subelementos** (un nivel), con contador de hijos marcados.
- Reordenación por arrastre con **autoscroll** en los bordes superior e inferior.
- Funciona sin conexión (copia local) y sincroniza con el servidor.
- Conexión configurable desde Ajustes:
  - sin autenticación,
  - autenticación básica (usuario y contraseña),
  - cabeceras HTTP personalizadas (por ejemplo `Authorization: Bearer TOKEN`).
- Título de la app editable (solo en el dispositivo).
- Tema claro/oscuro y colores dinámicos en Android 12+.

## Compilar la app

1. Abre la carpeta del proyecto en Android Studio (JDK 17).
2. Espera al Gradle Sync (AGP 8.5.2, Gradle 8.7, Kotlin 1.9.24, Compose BOM 2024.06.00).
3. Ejecuta el módulo `app`, o desde terminal:

```bash
./gradlew assembleDebug
```

El APK queda en `app/build/outputs/apk/debug/`. Es necesario que exista el wrapper de Gradle (`gradlew`, `gradle-wrapper.jar`); si falta, genéralo con `gradle wrapper` o desde Android Studio.

## Servidor

Está en `server/server.py`. Solo requiere Python 3, sin dependencias.

### Prueba rápida

```bash
cd server
DATA_FILE=./data.json PORT=8787 python3 server.py
curl http://localhost:8787/health
```

### Instalación con systemd

```bash
sudo useradd -r -s /usr/sbin/nologin todolist
sudo mkdir -p /opt/iecxiv-todolist
sudo cp server/server.py /opt/iecxiv-todolist/
sudo cp server/iecxiv-todolist.service /etc/systemd/system/
sudo nano /etc/systemd/system/iecxiv-todolist.service   # configura la autenticación
sudo systemctl daemon-reload
sudo systemctl enable --now iecxiv-todolist
```

### Variables de entorno

| Variable | Por defecto | Descripción |
|---|---|---|
| `HOST` | `0.0.0.0` | Interfaz de escucha |
| `PORT` | `8787` | Puerto |
| `DATA_FILE` | `/var/lib/iecxiv-todolist/data.json` | Fichero de datos |
| `BASIC_USER` / `BASIC_PASS` | — | Autenticación básica |
| `TOKEN` | — | `Authorization: Bearer <TOKEN>` |
| `HEADER_NAME` / `HEADER_VALUE` | — | Cabecera personalizada (p. ej. `X-Api-Key`) |

Si se activan varios métodos, basta con que se cumpla uno. Si no se activa ninguno, el acceso queda abierto: úsalo solo en una red de confianza.

### HTTPS

Para usar token o contraseña fuera de tu red local, pon el servidor detrás de un proxy inverso con HTTPS. Ejemplo con Caddy:

```
lista.tudominio.es {
    reverse_proxy 127.0.0.1:8787
}
```

La app usa el esquema de la URL configurada (`http://` o `https://`). Con certificados autofirmados, Android los rechazará salvo que instales la CA en el dispositivo.

### Guías por plataforma

Instalación paso a paso del servidor (sin autenticación, autenticación básica o token Bearer):

- [Synology (Container Manager)](SYNOLOGY.es.md)
- [Proxmox (contenedor LXC)](PROXMOX.es.md)

### API

| Método | Ruta | Descripción |
|---|---|---|
| `GET` | `/health` | Comprobación de estado (sin autenticación) |
| `GET` | `/api/state` | Devuelve el estado completo |
| `POST` | `/api/sync` | Envía el estado local, el servidor lo fusiona y devuelve el resultado |

## Sincronización

Cada lista y cada elemento tiene un `id`, una marca de tiempo `upd` y un indicador de borrado `del`. Al sincronizar, el servidor fusiona por `id` y gana el cambio más reciente de cada entidad. Los borrados se conservan como marcas durante 30 días.

La app sincroniza 0,5 s después de cada cambio y cada 15 s con la app abierta. Para que la fusión sea correcta, los relojes de los dispositivos deben estar en hora.

## Estructura

```
app/src/main/java/iecxiv/todolist/
├── MainActivity.kt   # Actividad y bucle de sincronización
├── MainVM.kt         # Estado y operaciones
├── Models.kt         # Modelo de datos, JSON y fusión
├── Store.kt          # Persistencia local y ajustes de conexión
├── Api.kt            # Cliente HTTP
├── Ui.kt             # Pantalla principal, pestañas y ajustes
├── ItemsUi.kt        # Lista de elementos y subelementos
├── Prefs.kt          # Título de la app
└── Theme.kt
server/
├── server.py
└── iecxiv-todolist.service
```

## Copia de seguridad

Basta con copiar el fichero indicado en `DATA_FILE`.

## Licencia

Distribuido bajo la licencia [MIT](LICENSE).
