#!/data/data/com.termux/files/usr/bin/bash
# Dùng: bash ~/Crisp/capnhat.sh "ghi chú"   (chép Crisp*.zip mới vào thư mục Download trước)
Z=$(ls -t ~/storage/downloads/Crisp*.zip 2>/dev/null | head -1)
[ -z "$Z" ] && { echo "Không thấy Crisp*.zip trong Download"; exit 1; }
cd ~ && unzip -oq "$Z" -d ~ && cd ~/Crisp || exit 1
git add -A && git commit -qm "${1:-update}" && git push
echo "Xong! Đợi ~8 phút GitHub build, rồi mở app Crisp để cập nhật."
