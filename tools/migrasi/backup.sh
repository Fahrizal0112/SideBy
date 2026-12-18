#!/usr/bin/env bash
# Cadangkan semua data Sideby (pengaturan, chat, foto, voice note) dari HP yang tersambung lewat USB.
# Pemakaian:  tools/migrasi/backup.sh [nama-berkas.tar]
DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "$DIR/common.sh"

OUT="${1:-$HOME/Documents/Sideby-backup/sideby-$(date +%Y%m%d-%H%M%S).tar}"
mkdir -p "$(dirname "$OUT")"

cek_hp
cek_run_as

echo "==> Mencadangkan data Sideby dari HP..."
"$ADB" exec-out "run-as $PKG tar cf - shared_prefs files" > "$OUT"

# Periksa hasilnya benar-benar arsip yang utuh dan berisi pengaturan.
if ! tar tf "$OUT" >/dev/null 2>&1; then
  echo "Cadangan rusak. Jangan lanjut menghapus aplikasi." >&2
  rm -f "$OUT"
  exit 1
fi
if ! tar tf "$OUT" | grep -q "shared_prefs/"; then
  echo "Cadangan tidak berisi pengaturan. Jangan lanjut menghapus aplikasi." >&2
  exit 1
fi
FOTO="$(tar tf "$OUT" | grep -c 'files/photos/.*\.jpg' || true)"
UKURAN="$(du -h "$OUT" | awk '{print $1}')"
echo "SELESAI: $OUT"
echo "Ukuran $UKURAN, berisi $FOTO foto."
