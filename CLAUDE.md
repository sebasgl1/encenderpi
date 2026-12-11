# EncenderPi

App Android de un botón para encender el PC de Sebas desde cualquier lugar, usando su Raspberry Pi como puente para el Wake on LAN.

## Cómo funciona

```
Celular (app / widget) --Tailscale--> Raspberry Pi (servidor pequeño) --Magic Packet--> PC
```

1. **pi-server/**: servidor HTTP en Python que corre en la Pi.
2. **android/**: app en Kotlin + Jetpack Compose con botón grande, estado del PC y widget de pantalla de inicio.
3. **Red**: Tailscale en la Pi y en el celular. No se abren puertos en el router.

## Datos del montaje

- **Raspberry Pi 3 B+**: hostname `sebasremotepi`, usuario `sebas`, IP LAN fija `192.168.1.12` (Wi-Fi, conexión `netplan-wlan0-SebasNet-Plus`). Raspberry Pi OS Lite 64 bits.
- En la Pi ya corre **Pi-hole** (usa los puertos 53 y 80): el servidor NO debe usar el puerto 80. Usar **8765**.
- **PC**: Windows, placa Gigabyte X570 Aorus Elite, red Intel I211 por cable, IP LAN `192.168.1.4` (no es fija). Wake on LAN ya probado y funcionando desde apagado (ErP off, inicio rápido off).
- **MAC del PC** (Intel I211): `D8:5E:D3:01:C3:79`.
- El paquete `wakeonlan` ya está instalado en la Pi, pero el servidor debe mandar el Magic Packet él mismo (socket UDP broadcast a `192.168.1.255:9`) para no depender de nada externo.
- **Tailscale** instalado en la Pi (1.106.4, Debian trixie) con `--accept-dns=false` para no romper Pi-hole. IP de Tailscale de la Pi: `100.91.62.83`.
- Raspberry Pi Connect está activo en la Pi como plan B (terminal web + alias `prender`).

## pi-server (Python)

- Solo librería estándar (`http.server`, `socket`, `subprocess`); nada de pip.
- Endpoints:
  - `GET /status` → `{"pc": "on" | "off"}` (ping a la IP del PC, o chequeo TCP al puerto 3389/445).
  - `POST /wake` → manda el Magic Packet y responde `{"ok": true}`.
- Autenticación: header `X-Token` con un token guardado en un archivo de config de la Pi.
- Config en `/etc/encenderpi.conf` o `~/.config/encenderpi.json`: MAC, IP del PC, broadcast, puerto, token.
- Servicio `systemd` para que arranque solo y se reinicie si falla.
- Script `install.sh` para copiarlo a la Pi y activarlo con pocos comandos.

## android (Kotlin)

- Jetpack Compose, una sola pantalla: botón grande "Encender PC" y estado (Apagado / Encendiendo… / Encendido), que se refresca solo cada pocos segundos.
- Widget de pantalla de inicio (Glance) que enciende el PC con un toque y muestra el estado.
- Pantalla de ajustes: dirección de la Pi (IP de Tailscale o nombre MagicDNS `sebasremotepi`), puerto y token.
- Sin anuncios, sin cuentas, en español.

## Reglas de trabajo

- Responder en español y corto. Sebas no programa mucho: explicar los comandos que tenga que correr él, paso a paso.
- **No compilar ni lanzar compilaciones automáticamente.** Juntar cambios y compilar solo cuando Sebas lo diga.
- Repo en GitHub: `sebasgl1/encenderpi`. El workflow compila el APK y lo publica **directo en Releases**, conservando las versiones anteriores. **No usar artefactos de Actions** (su cuenta gratis se llena).
- Entregar el APK como enlace de descarga directa del Release.
- En el PC, si hace falta Python, usar el que ya tiene instalado; no instalar otro Python ni entornos aparte.

## Pendiente

1. ~~Sacar la MAC del PC.~~ Hecho.
2. Tailscale: Pi lista (`100.91.62.83`); falta instalarlo en el celular con la misma cuenta.
3. `pi-server` escrito y probado en el PC; falta instalarlo en la Pi (`sudo bash install.sh`).
4. App Android y widget escritos (sin compilar todavía).
5. Workflow de Releases escrito. Firma del APK en `firma/` (fuera de git): subir `KEYSTORE_BASE64` y `KEYSTORE_PASSWORD` como secretos del repo. Falta crear el repo en GitHub (no hay `gh` en el PC).
