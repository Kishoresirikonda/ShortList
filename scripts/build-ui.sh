#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BACKEND_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
UI_DIR="${BACKEND_DIR}/../shortlist-ui"
STATIC_DIR="${BACKEND_DIR}/src/main/resources/static"

if [ ! -d "${UI_DIR}" ]; then
  echo "Error: UI directory not found at ${UI_DIR}" >&2
  exit 1
fi

echo "Building React UI in ${UI_DIR}..."
(
  cd "${UI_DIR}"
  npm ci
  npm run build
)

echo "Copying dist/* into ${STATIC_DIR}..."
rm -rf "${STATIC_DIR}"
mkdir -p "${STATIC_DIR}"
cp -R "${UI_DIR}/dist/." "${STATIC_DIR}/"

echo "Frontend bundle copied to ${STATIC_DIR}."
