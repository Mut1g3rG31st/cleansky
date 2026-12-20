#!/usr/bin/env bash
# CleanSky security audit. Prints the number of problems; must be 0.
# 1) No network/reflection/process/session code anywhere except the one approved file.
# 2) The approved file (net/HypixelApi.java) has no session/token/reflection/process code and only the two allowed hosts.
# 3) Base64 only as the decoder for the Profile Viewer's item data (features/pv/ItemData.java), nowhere else, never an encoder.
cd "$(dirname "$0")/.." || exit 1
API=src/main/java/dev/cleansky/net/HypixelApi.java
PVI=src/main/java/dev/cleansky/features/pv/ItemData.java
a=$(grep -rnEi 'java\.net|HttpURLConnection|HttpClient|Socket|ProcessBuilder|Runtime\.|Class\.forName|ClassLoader|\.reflect\.|getAccessToken|getSessionId|Base64|webhook|\.exec\(' src --exclude="$(basename $API)" \
  | grep -vE "^$PVI:[0-9]+:(import java\.util\.Base64;|\s+byte\[\] bytes = Base64\.getDecoder\(\)\.decode\(data\);|\s+\*.*)$" | wc -l)
e=$(grep -cEi 'getEncoder|Files\.|FileOutputStream|FileWriter|getUser|session|token|HypixelApi' "$PVI")
f=$(grep -c 'Base64' "$PVI" | awk '{print ($1 > 3) ? $1 - 3 : 0}')
b=$(grep -nEi 'Socket|ProcessBuilder|Runtime\.|Class\.forName|ClassLoader|\.reflect\.|getAccessToken|getSessionId|getUser|session|token|Base64|webhook|\.exec\(|accounts\.json|launcher' "$API" | grep -v '^\s*[0-9]*:\s*\*' | grep -v '^\s*[0-9]*:\s*//' | wc -l)
c=$(grep -oE 'https?://[A-Za-z0-9.-]+' "$API" | grep -vxE 'https://api\.(hypixel\.net|mojang\.com)' | wc -l)
d=$(grep -rln 'java\.net' src/main/java | grep -v "$API" | wc -l)
echo $((a + b + c + d + e + f))
