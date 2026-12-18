#!/usr/bin/env bash
# Pindah ke APK baru yang kunci tanda tangannya berbeda, tanpa kehilangan data:
# cadangkan -> hapus aplikasi lama -> pasang APK baru -> kembalikan data.
# Pemakaian:  tools/migrasi/pindah-kunci.sh path/ke/Sideby-Phone-baru.apk
DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "$DIR/common.sh"

APK="${1:-}"
if [ -z "$APK" ] || [ ! -f "$APK" ]; then
  echo "Pemakaian: $0 path/ke/Sideby-Phone-baru.apk" >&2
  exit 1
fi

cek_hp
cek_run_as

BACKUP="$HOME/Documents/Sideby-backup/sideby-$(date +%Y%m%d-%H%M%S).tar"
"$DIR/backup.sh" "$BACKUP"

echo
echo "Cadangan aman di: $BACKUP"
echo "Langkah berikutnya MENGHAPUS aplikasi Sideby lama dari HP lalu memasang yang baru."
read -r -p "Lanjut? (ketik ya): " JAWAB
[ "$JAWAB" = "ya" ] || { echo "Dibatalkan. Tidak ada yang diubah di HP."; exit 0; }

"$ADB" uninstall "$PKG"
"$ADB" install "$APK"
"$DIR/restore.sh" "$BACKUP"
echo
echo "Selesai. Kalau ada masalah, cadangan tetap ada di: $BACKUP"
