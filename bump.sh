#!/usr/bin/env bash
set -e
source version.properties
MODE="${1:-patch}"
if [ "$MODE" = "minor" ]; then
  VERSION_MINOR=$((VERSION_MINOR + 1))
  VERSION_PATCH=0
else
  VERSION_PATCH=$((VERSION_PATCH + 1))
fi
printf "VERSION_MAJOR=%s\nVERSION_MINOR=%s\nVERSION_PATCH=%s\n" "$VERSION_MAJOR" "$VERSION_MINOR" "$VERSION_PATCH" > version.properties
echo "v${VERSION_MAJOR}.${VERSION_MINOR}.${VERSION_PATCH}"
