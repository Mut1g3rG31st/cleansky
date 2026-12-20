#!/usr/bin/env bash
# CleanSky security audit. Prints the number of problems; must be 0.
# 1) No network/reflection/process/session code anywhere except the one approved file.
# 2) The approved file (net/HypixelApi.java) has no session/token/reflection/process code and only the two allowed hosts.
cd "$(dirname "$0")/.." || exit 1
API=src/main/java/dev/cleansky/net/HypixelApi.java
a=$(grep -rnEi 'java\.net|HttpURLConnection|HttpClient|Socket|ProcessBuilder|Runtime\.|Class\.forName|ClassLoader|\.reflect\.|getAccessToken|getSessionId|Base64|webhook|\.exec\(' src --exclude="$(basename $API)" | wc -l)
b=$(grep -nEi 'Socket|ProcessBuilder|Runtime\.|Class\.forName|ClassLoader|\.reflect\.|getAccessToken|getSessionId|getUser|session|token|Base64|webhook|\.exec\(|accounts\.json|launcher' "$API" | grep -v '^\s*[0-9]*:\s*\*' | grep -v '^\s*[0-9]*:\s*//' | wc -l)
c=$(grep -oE 'https?://[A-Za-z0-9.-]+' "$API" | grep -vxE 'https://api\.(hypixel\.net|mojang\.com)' | wc -l)
d=$(grep -rln 'java\.net' src/main/java | grep -v "$API" | wc -l)
echo $((a + b + c + d))
