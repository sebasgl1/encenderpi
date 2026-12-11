#!/bin/bash
# Instala EncenderPi en la Raspberry Pi.
# Uso (en la Pi, dentro de la carpeta pi-server):  sudo bash install.sh
set -e

if [ "$(id -u)" -ne 0 ]; then
  echo "Córrelo con sudo:  sudo bash install.sh"
  exit 1
fi

DIR="$(cd "$(dirname "$0")" && pwd)"
RUN_USER="${SUDO_USER:-sebas}"
CONF=/etc/encenderpi.conf

echo "-> Copiando el servidor a /opt/encenderpi"
install -d /opt/encenderpi
install -m 755 "$DIR/encenderpi.py" /opt/encenderpi/encenderpi.py

if [ ! -f "$CONF" ]; then
  echo "-> Creando $CONF con un token nuevo"
  TOKEN="$(python3 -c 'import secrets; print(secrets.token_urlsafe(24))')"
  cat > "$CONF" <<EOF
{
  "mac": "D8:5E:D3:01:C3:79",
  "pc_ip": "192.168.1.4",
  "broadcast": "192.168.1.255",
  "port": 8765,
  "check_ports": [3389, 445],
  "token": "$TOKEN"
}
EOF
else
  echo "-> $CONF ya existe, lo dejo como está"
fi
chown root:"$RUN_USER" "$CONF"
chmod 640 "$CONF"

echo "-> Activando el servicio"
sed "s/^User=.*/User=$RUN_USER/" "$DIR/encenderpi.service" > /etc/systemd/system/encenderpi.service
systemctl daemon-reload
systemctl enable encenderpi >/dev/null 2>&1
systemctl restart encenderpi
sleep 2

if systemctl is-active --quiet encenderpi; then
  echo
  echo "Listo. EncenderPi está corriendo en el puerto 8765."
else
  echo "Algo falló. Mira el error con:  journalctl -u encenderpi -n 30"
  exit 1
fi

TOKEN="$(python3 -c "import json; print(json.load(open('$CONF'))['token'])")"
echo
echo "Tu token (cópialo en la app):"
echo "    $TOKEN"
echo
echo "Prueba rápida:"
echo "    curl -H 'X-Token: $TOKEN' http://localhost:8765/status"
