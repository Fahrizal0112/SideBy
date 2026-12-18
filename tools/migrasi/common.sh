#!/usr/bin/env bash
# Dipakai bersama oleh skrip cadangan / pemulihan / pindah kunci.
set -euo pipefail

ADB="${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}"
PKG="com.sideby.mobile"

if [ ! -x "$ADB" ]; then
  ADB="$(command -v adb || true)"
fi
if [ -z "$ADB" ] || [ ! -x "$ADB" ]; then
  echo "adb tidak ditemukan. Pasang Android platform-tools, atau jalankan: ADB=/jalur/ke/adb $0" >&2
  exit 1
fi

# Harus tepat satu HP yang tersambung dan sudah diizinkan.
cek_hp() {
  local n
  n="$("$ADB" devices | awk 'NR>1 && $2=="device"' | wc -l | tr -d ' ')"
  if [ "$n" = "0" ]; then
    echo "Tidak ada HP yang terdeteksi." >&2
    echo "Pastikan: kabel USB tersambung, USB debugging aktif, dan di HP muncul 'Izinkan debugging USB' lalu pilih Izinkan." >&2
    "$ADB" devices >&2
    exit 1
  fi
  if [ "$n" != "1" ]; then
    echo "Ada $n HP tersambung. Sisakan satu saja yang tersambung ke Mac." >&2
    exit 1
  fi
}

# Aplikasi lama harus bisa dibaca lewat run-as (build debug bisa).
cek_run_as() {
  if ! "$ADB" shell "run-as $PKG ls ." >/dev/null 2>&1; then
    echo "Tidak bisa membaca data Sideby di HP ini (aplikasi belum terpasang, atau bukan build debug)." >&2
    exit 1
  fi
}
