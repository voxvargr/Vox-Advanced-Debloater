#!/data/data/com.termux/files/usr/bin/bash
# Read-only phone-to-phone ADB smoke test. No root, no USB, no package changes.
set -euo pipefail
command -v adb >/dev/null || { echo 'Run pkg install android-tools first.'; exit 1; }
echo 'VAD transport smoke test — turn off VPN/Tailscale and use the same Wi-Fi.'
echo 'Only connect to a device you own or have permission to debug.'
adb start-server >/dev/null
adb mdns services || true
read -r -p 'Target private IPv4 address: ' host
if ! [[ $host =~ ^(10\.[0-9]{1,3}\.[0-9]{1,3}\.[0-9]{1,3}|192\.168\.[0-9]{1,3}\.[0-9]{1,3}|172\.(1[6-9]|2[0-9]|3[01])\.[0-9]{1,3}\.[0-9]{1,3})$ ]]; then echo 'Private IPv4 required.'; exit 1; fi
IFS=. read -r -a octets <<< "$host"
for n in "${octets[@]}"; do [[ $n =~ ^(0|[1-9][0-9]{0,2})$ ]] && (( 10#$n <= 255 )) || { echo 'Invalid IPv4'; exit 1; }; done
port_ok(){ [[ $1 =~ ^[1-9][0-9]{0,4}$ ]] && (( $1 <= 65535 )); }
read -r -p 'Pairing port (blank if previously paired): ' pair
if [[ -n $pair ]]; then port_ok "$pair" || exit 1; adb pair "$host:$pair"; fi
read -r -p 'Connection port (main wireless debugging screen): ' port
port_ok "$port" || exit 1
serial="$host:$port"
trap 'adb disconnect "$serial" >/dev/null 2>&1 || true' EXIT
adb connect "$serial"
[[ $(adb -s "$serial" get-state) == device ]]
root="$HOME/vad-test-$(date +%Y%m%d-%H%M%S)"
mkdir -m 700 "$root"
for prop in ro.product.manufacturer ro.product.model ro.build.version.release ro.build.fingerprint; do printf '%s: ' "$prop"; adb -s "$serial" shell getprop "$prop"; done | tee "$root/device.txt"
adb -s "$serial" shell pm list packages -u --user 0 > "$root/all.txt"
adb -s "$serial" shell pm list packages --user 0 > "$root/installed.txt"
adb -s "$serial" shell pm list packages -d --user 0 > "$root/disabled.txt"
adb -s "$serial" shell pm list packages -s -u --user 0 > "$root/system.txt"
wc -l "$root/"*.txt
printf '\nRead-only snapshots saved to %s\n' "$root"
echo 'No packages changed. You can revoke pairing on the target after testing.'
