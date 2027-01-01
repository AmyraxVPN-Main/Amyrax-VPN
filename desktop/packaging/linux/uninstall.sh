#!/bin/sh
# Removes Amyrax VPN of this user. Settings and configs stay, unless you add --with-data.
set -eu

ID=com.amyrax.vpn
home=$(cd "$(dirname "$0")" && pwd -P)
data=${XDG_DATA_HOME:-"$HOME/.local/share"}
own="$data/amyrax-vpn"

fail() { printf '%s\n' "$*" >&2; exit 1; }
[ -x "$home/bin/AmyraxVPN" ] && [ -f "$home/version" ] || fail "This is not the folder of Amyrax VPN: $home"

for place in /proc/[0-9]*; do
    [ "$(readlink "$place/exe" 2>/dev/null)" != "$home/bin/AmyraxVPN" ] || fail "Amyrax VPN is open. Please quit it from the icon beside the clock first."
done

"$home/lib/app/resources/amyrax-tunnel" clean-up > /dev/null 2>&1 || true
[ ! -f "$own/system-proxy.sh" ] || sh "$own/system-proxy.sh" > /dev/null 2>&1 || true

[ "$(readlink "$HOME/.local/bin/amyrax-vpn" 2>/dev/null)" != "$home/bin/AmyraxVPN" ] || rm -f "$HOME/.local/bin/amyrax-vpn"
rm -f "$data/applications/$ID.desktop" "$data"/icons/hicolor/*/apps/"$ID.png"
command -v update-desktop-database > /dev/null 2>&1 && update-desktop-database -q "$data/applications" 2>/dev/null || true
command -v kbuildsycoca6 > /dev/null 2>&1 && kbuildsycoca6 > /dev/null 2>&1 || true
rm -rf "$home"

if [ "${1:-}" = --with-data ]; then
    rm -rf "$own"
    echo "Amyrax VPN and its settings are removed."
else
    echo "Amyrax VPN is removed. Your settings are still in $own"
fi
