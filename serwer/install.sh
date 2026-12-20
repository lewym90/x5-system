#!/usr/bin/env bash
# Serwer X5 – instalacja / aktualizacja na Twoim serwerze (Ubuntu, root):
#   sudo git clone https://github.com/lewym90/x5-system /opt/x5/zrodlo
#   sudo bash /opt/x5/zrodlo/serwer/install.sh
# Aktualizacja później: sudo x5 aktualizuj
# Dotyka WYŁĄCZNIE swoich rzeczy: /opt/x5, /var/lib/x5, /etc/x5.env, /etc/systemd/system/x5.service, /usr/local/bin/x5,
# /etc/caddy/conf.d/x5.caddy i (raz) kanał „x5” w Gońcu. Nie zmienia Caddyfile ani plików innych aplikacji.
set -euo pipefail
ZRODLO="${X5_ZRODLO:-$(cd "$(dirname "${BASH_SOURCE[0]:-$0}")/.." 2>/dev/null && pwd)}"
APP=/opt/x5/app; DANE=/var/lib/x5
[ "$(id -u)" = 0 ] || { echo "Uruchom jako root (sudo)."; exit 1; }
[ -f "$ZRODLO/serwer/x5serwer.py" ] || { echo "Nie znalazłem kodu w '$ZRODLO' – sklonuj repozytorium do /opt/x5/zrodlo."; exit 1; }
echo "== Serwer X5: instalacja / aktualizacja (kod z $ZRODLO, wersja $(git -C "$ZRODLO" rev-parse --short HEAD 2>/dev/null || echo '?'))"

# 1. Python i git (zwykle już są w Ubuntu)
command -v python3 >/dev/null || { apt-get update -qq && apt-get install -y -qq python3; }
command -v git >/dev/null || { apt-get update -qq && apt-get install -y -qq git; }
python3 -c 'import sys; sys.exit(0 if sys.version_info >= (3, 8) else 1)' || { echo "!! Potrzebny Python 3.8 albo nowszy."; exit 1; }

# 2. użytkownik i katalogi
id x5 >/dev/null 2>&1 || useradd --system --home "$DANE" --shell /usr/sbin/nologin x5
mkdir -p "$APP" "$DANE"; chown x5:x5 "$DANE"; chmod 700 "$DANE"
install -m 644 "$ZRODLO/serwer/x5serwer.py" "$APP/x5serwer.py"
install -m 755 "$ZRODLO/serwer/x5.sh" /usr/local/bin/x5

# 3. ustawienia (raz wybrane zostają w /etc/x5.env)
if [ ! -f /etc/x5.env ]; then
  wolny() { local p=$1; while ss -ltnH "( sport = :$p )" 2>/dev/null | grep -q .; do p=$((p+1)); done; echo $p; }
  HOST=$(grep -ohE '[0-9a-z-]+\.sslip\.io' /etc/caddy/Caddyfile /etc/caddy/conf.d/*.caddy 2>/dev/null | head -1 || true)
  [ -n "$HOST" ] || HOST="$(curl -fsS -m 10 https://api.ipify.org 2>/dev/null | tr . -).sslip.io"
  printf 'X5_PORT=%s\nX5_DANE=%s\nX5_ADRES=https://%s/x5-api\nX5_GONIEC=\nX5_GONIEC_KLUCZ=\nX5_GITHUB=\n' "$(wolny 18960)" "$DANE" "$HOST" > /etc/x5.env
  chmod 640 /etc/x5.env; chgrp x5 /etc/x5.env
fi
grep -q '^X5_ZRODLO=' /etc/x5.env && sed -i "s|^X5_ZRODLO=.*|X5_ZRODLO=$ZRODLO|" /etc/x5.env || echo "X5_ZRODLO=$ZRODLO" >> /etc/x5.env
. /etc/x5.env
echo "-- port $X5_PORT, adres $X5_ADRES"

# 4. Goniec: własny kanał „x5” (osobna grupa w WhatsAppie) – tylko gdy Goniec jest i kanału jeszcze nie mamy
if [ -z "${X5_GONIEC_KLUCZ:-}" ] && command -v goniec >/dev/null && [ -f /etc/goniec.env ]; then
  . /etc/goniec.env
  ODP=$(goniec kanal x5 "X5" 2>/dev/null || goniec klucz x5 2>/dev/null || true)
  KL=$(printf '%s' "$ODP" | python3 -c 'import sys,re,json
t=sys.stdin.read(); m=re.search(r"\{.*\}", t, re.S)
print(json.loads(m.group(0)).get("klucz","") if m else "")' 2>/dev/null || true)
  if [ -n "$KL" ]; then
    sed -i "s|^X5_GONIEC=.*|X5_GONIEC=http://127.0.0.1:${GONIEC_PORT}|; s|^X5_GONIEC_KLUCZ=.*|X5_GONIEC_KLUCZ=$KL|" /etc/x5.env
    echo "-- Goniec: kanał x5 gotowy (grupa „X5” w WhatsAppie)"
  else
    echo "!! Goniec: nie udało się założyć kanału x5 – powiadomienia o parkowaniu ruszą po: sudo x5 goniec"
  fi
  . /etc/x5.env
fi

# 5. usługa systemd
cat > /etc/systemd/system/x5.service <<UNIT
[Unit]
Description=Serwer X5 (kilometrówka, parkowanie, raporty radia)
After=network-online.target
Wants=network-online.target

[Service]
User=x5
Group=x5
EnvironmentFile=/etc/x5.env
Environment=HOME=$DANE
WorkingDirectory=$DANE
ExecStart=/usr/bin/python3 $APP/x5serwer.py
Restart=always
RestartSec=5
MemoryMax=300M
NoNewPrivileges=true
ProtectSystem=strict
ProtectHome=true
PrivateTmp=true
ReadWritePaths=$DANE

[Install]
WantedBy=multi-user.target
UNIT
systemctl daemon-reload
systemctl enable x5 >/dev/null 2>&1
systemctl restart x5

# 6. Caddy – adres publiczny …/x5-api (wzór z trasy Łącznika, jak Goniec; bez ruszania Caddyfile i cudzych plików)
if command -v caddy >/dev/null && [ -d /etc/caddy/conf.d ]; then
  if [ ! -f /etc/caddy/conf.d/x5.caddy ]; then
    LP=$(grep -oE '(127\.0\.0\.1|localhost):[0-9]+' /etc/caddy/conf.d/lacznik.caddy 2>/dev/null | head -1 | cut -d: -f2 || true)
    if [ -n "$LP" ] && grep -q 'lacznik-api' /etc/caddy/conf.d/lacznik.caddy; then
      sed -e 's/lacznik-api/x5-api/g' -e "s/:${LP}\b/:${X5_PORT}/g" -e '/flush_interval/d' \
        /etc/caddy/conf.d/lacznik.caddy > /etc/caddy/conf.d/x5.caddy
      if caddy validate --config /etc/caddy/Caddyfile --adapter caddyfile >/dev/null 2>&1; then
        systemctl reload caddy && echo "-- Caddy: dodana trasa /x5-api"
      else
        rm -f /etc/caddy/conf.d/x5.caddy; echo "!! Caddy: wzorzec nie przeszedł sprawdzenia – trasa NIE dodana (inne aplikacje bez zmian)."
      fi
    else
      echo "!! Caddy: nie znalazłem wzorca (lacznik.caddy) – trasa /x5-api → 127.0.0.1:${X5_PORT} do dodania ręcznie."
    fi
  else
    sed -i -E "s/(127\.0\.0\.1|localhost):[0-9]+/127.0.0.1:${X5_PORT}/" /etc/caddy/conf.d/x5.caddy
    caddy validate --config /etc/caddy/Caddyfile --adapter caddyfile >/dev/null 2>&1 && systemctl reload caddy || true
  fi
fi

sleep 2
if curl -fsS -m 5 "http://127.0.0.1:${X5_PORT}/zdrowie" >/dev/null && curl -fsS -m 10 "${X5_ADRES}/zdrowie" >/dev/null; then
  echo "== Serwer X5 działa (także z internetu: ${X5_ADRES})"
elif systemctl is-active --quiet x5; then
  echo "!! Serwer X5 działa, ale adres ${X5_ADRES} nie odpowiada – sprawdź trasę w Caddy."
else
  echo "!! Serwer X5 nie wystartował – zobacz: sudo x5 dziennik"
fi
echo
echo "Kod do radia (ważny 30 min): $(x5 paruj | tail -1)"
echo "Na radiu: Ustawienia → System → Serwer X5 → Połącz → wpisz kod."
