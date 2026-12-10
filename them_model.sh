#!/data/data/com.termux/files/usr/bin/bash
# Tải model AI (Real-ESRGAN General x4v3, TFLite float) vào project. Chạy 1 lần: bash ~/Crisp/them_model.sh
pkg install -y curl unzip >/dev/null 2>&1
cd ~ && curl -L -o sr.zip "https://qaihub-public-assets.s3.us-west-2.amazonaws.com/qai-hub-models/models/real_esrgan_general_x4v3/releases/v0.67.0/real_esrgan_general_x4v3-tflite-float.zip" || exit 1
rm -rf sr_tmp && mkdir sr_tmp && unzip -oq sr.zip -d sr_tmp
F=$(find sr_tmp -name "*.tflite" | head -1)
[ -z "$F" ] && { echo "Không thấy file .tflite trong zip"; exit 1; }
mkdir -p ~/Crisp/app/src/main/assets && cp "$F" ~/Crisp/app/src/main/assets/sr.tflite
ls -la ~/Crisp/app/src/main/assets/
echo "Xong. Giờ chạy: cd ~/Crisp && git add -A && git commit -m model && git push"
