#!/usr/bin/env bash
# Polecenie `x5` na serwerze (instalowane jako /usr/local/bin/x5 przez serwer/install.sh). Uruchamiaj jako root: sudo x5 ...
set -euo pipefail
[ -f /etc/x5.env ] && . /etc/x5.env
APP=/opt/x5/app/x5serwer.py
DANE="${X5_DANE:-/var/lib/x5}"
[ "$(id -u)" = 0 ] || { echo "Uruchom jako root: sudo x5 ..."; exit 1; }
jako_x5() { sudo -u x5 env $(grep -v '^#' /etc/x5.env | xargs) python3 "$APP" "$@"; }
ustaw() { grep -q "^$1=" /etc/x5.env && sed -i "s|^$1=.*|$1=$2|" /etc/x5.env || echo "$1=$2" >> /etc/x5.env; }

case "${1:-pomoc}" in
  stan)       systemctl is-active x5 >/dev/null && echo "usługa: działa" || echo "usługa: NIE działa"; jako_x5 stan ;;
  paruj)      echo "Kod do radia (ważny 30 minut):"; jako_x5 kod ;;
  link)       jako_x5 link ;;
  zgloszenia) jako_x5 zgloszenia ;;
  goniec)     [ -f /etc/goniec.env ] && . /etc/goniec.env || { echo "Nie ma Gońca na tym serwerze."; exit 1; }
              ODP=$(goniec kanal x5 "X5" 2>/dev/null || goniec klucz x5)
              KL=$(printf '%s' "$ODP" | python3 -c 'import sys,re,json
t=sys.stdin.read(); m=re.search(r"\{.*\}", t, re.S); print(json.loads(m.group(0)).get("klucz","") if m else "")')
              [ -n "$KL" ] || { echo "Nie dostałem klucza z Gońca:"; echo "$ODP"; exit 1; }
              ustaw X5_GONIEC "http://127.0.0.1:${GONIEC_PORT}"; ustaw X5_GONIEC_KLUCZ "$KL"
              systemctl restart x5; echo "Kanał x5 w Gońcu podłączony." ;;
  github)     REPO="${2:-git@github.com:lewym90/x5-raporty.git}"
              mkdir -p "$DANE/ssh"
              [ -f "$DANE/ssh/x5_deploy" ] || ssh-keygen -q -t ed25519 -N "" -C "serwer-x5" -f "$DANE/ssh/x5_deploy"
              chown -R x5:x5 "$DANE/ssh"; chmod 700 "$DANE/ssh"
              ustaw X5_GITHUB "$REPO"; systemctl restart x5
              echo "Repozytorium raportów: $REPO"
              echo "Dodaj ten klucz w GitHubie: repozytorium → Settings → Deploy keys → Add deploy key,"
              echo "zaznacz „Allow write access”, tytuł: serwer X5. Klucz (cała linia):"
              echo; cat "$DANE/ssh/x5_deploy.pub" ;;
  dziennik)   journalctl -u x5 -n "${2:-80}" --no-pager ;;
  aktualizuj) Z="${X5_ZRODLO:-/opt/x5/zrodlo}"
              echo "Pobieram nową wersję z GitHuba do $Z..."
              git -C "$Z" pull --ff-only && bash "$Z/serwer/install.sh" ;;
  *) cat <<'POMOC'
Serwer X5 – polecenia (jako root):
  x5 stan          czy działa, ile tras i punktów, link do kilometrówki
  x5 paruj         nowy kod do połączenia radia (Ustawienia → System → Serwer X5)
  x5 link          link do kilometrówki (strona na telefon)
  x5 goniec        podłącz (ponownie) kanał „X5” w Gońcu – powiadomienia o parkowaniu i raportach
  x5 github        kopie raportów i zwiadu radia do prywatnego repozytorium GitHub (klucz do dodania)
  x5 zgloszenia    fotoradary zgłoszone z radia (przytrzymanie palca na mapie)
  x5 dziennik [N]  ostatnie wpisy dziennika usługi
  x5 aktualizuj    pobierz i zainstaluj nową wersję serwera
POMOC
  ;;
esac
