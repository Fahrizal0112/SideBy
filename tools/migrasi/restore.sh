#!/usr/bin/env bash
# Kembalikan data Sideby dari berkas cadangan ke HP yang tersambung. Aplikasi harus sudah terpasang
# dan JANGAN dibuka dulu sebelum skrip ini selesai.
# Pemakaian:  tools/migrasi/restore.sh berkas-cadangan.tar
DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "$DIR/common.sh"

TAR="${1:-}"
if [ -z "$TAR" ] || [ ! -f "$TAR" ]; then
  echo "Pemakaian: $0 berkas-cadangan.tar" >&2
  exit 1
fi
tar tf "$TAR" >/dev/null 2>&1 || { echo "Berkas cadangan rusak." >&2; exit 1; }

cek_hp
cek_run_as

echo "==> Mengembalikan data Sideby ke HP..."
"$ADB" shell am force-stop "$PKG"
"$ADB" push "$TAR" /data/local/tmp/sideby-restore.tar >/dev/null
"$ADB" shell chmod 644 /data/local/tmp/sideby-restore.tar
if ! "$ADB" shell "run-as $PKG tar xf /data/local/tmp/sideby-restore.tar"; then
  echo "Cara pertama gagal, mencoba cara kedua..."
  "$ADB" shell "run-as $PKG tar xf -" < "$TAR"
fi
"$ADB" shell rm -f /data/local/tmp/sideby-restore.tar

JML="$("$ADB" shell "run-as $PKG ls files/photos 2>/dev/null | wc -l" | tr -d '\r ')"
echo "SELESAI. Foto di HP sekarang: ${JML:-0}. Silakan buka aplikasi Sideby."
