#!/bin/sh
# Installs Amyrax VPN for this user only. No password and no rights of the administrator are needed:
#   sh install.sh           installs or updates, and asks before it closes a running copy
#   sh install.sh --yes     the same without questions
set -eu

APP="Amyrax VPN"
ID=com.amyrax.vpn
here=$(cd "$(dirname "$0")" && pwd -P)
data=${XDG_DATA_HOME:-"$HOME/.local/share"}
home=${AMYRAX_HOME:-"$HOME/.local/opt/amyrax-vpn"}
bin="$HOME/.local/bin"
yes=${1:-}

fail() { printf '%s\n' "$*" >&2; exit 1; }

[ "$(id -u)" != 0 ] || [ "${AMYRAX_ROOT:-}" = 1 ] || fail "Please run this without sudo: $APP is installed for your own user."
[ "$(uname -m)" = x86_64 ] || fail "This package is for 64-bit PCs (x86_64). This computer is $(uname -m)."
[ -x "$here/bin/AmyraxVPN" ] || fail "The folder is not complete. Please unpack the whole file and start install.sh from there."
[ "$here" != "$home" ] || fail "$APP is already installed here. To update, unpack the new file and start its install.sh."

# The processes that run from the installed folder; the app takes its engines with it when it ends.
running() { for place in /proc/[0-9]*; do [ "$(readlink "$place/exe" 2>/dev/null)" != "$home/bin/AmyraxVPN" ] || printf '%s ' "${place#/proc/}"; done; }

old=$(running)
if [ -n "$old" ]; then
    if [ "$yes" != --yes ]; then
        printf '%s is open. Close it and go on? A connection will end. [y/N] ' "$APP"
        read -r answer || answer=
        case $answer in [yY]*) ;; *) fail "Nothing was changed." ;; esac
    fi
    kill $old 2>/dev/null || true
    tries=0
    while [ -n "$(running)" ]; do
        tries=$((tries + 1))
        [ $tries -le 100 ] || fail "$APP does not close. Please quit it from the icon beside the clock and try again."
        sleep 0.1
    done
fi

# The new folder is complete before it takes the place of the old one.
mkdir -p "$(dirname "$home")" "$bin" "$data/applications"
rm -rf "$home.new" "$home.old"
cp -R "$here" "$home.new"
[ ! -e "$home" ] || mv "$home" "$home.old"
mv "$home.new" "$home"
rm -rf "$home.old"

ln -sfn "$home/bin/AmyraxVPN" "$bin/amyrax-vpn"
for size in 16 22 24 32 48 64 128 256 512; do
    folder="$data/icons/hicolor/${size}x$size/apps"
    mkdir -p "$folder"
    cp "$home/icons/$size.png" "$folder/$ID.png"
done

cat > "$data/applications/$ID.desktop" <<ENTRY
[Desktop Entry]
Type=Application
Version=1.0
Name=$APP
GenericName=VPN
GenericName[fa]=وی‌پی‌ان
Comment=Fast and steady connection with one tap
Comment[fa]=اتصال سریع و پایدار با یک لمس
Exec="$home/bin/AmyraxVPN"
Icon=$ID
Terminal=false
Categories=Network;
Keywords=vpn;proxy;internet;amyrax;فیلترشکن;
StartupNotify=true
StartupWMClass=$ID
SingleMainWindow=true
ENTRY

command -v update-desktop-database > /dev/null 2>&1 && update-desktop-database -q "$data/applications" 2>/dev/null || true
command -v gtk-update-icon-cache > /dev/null 2>&1 && [ -f "$data/icons/hicolor/index.theme" ] && gtk-update-icon-cache -q "$data/icons/hicolor" 2>/dev/null || true
command -v kbuildsycoca6 > /dev/null 2>&1 && kbuildsycoca6 > /dev/null 2>&1 || true

printf '%s %s is installed. You find it in the menu of your desktop.\n' "$APP" "$(cat "$home/version")"
printf 'To remove it: sh "%s/uninstall.sh"\n' "$home"
