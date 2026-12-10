#!/usr/bin/env bash
set -euo pipefail

project_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
config_file="${MIND_CANVAS_CONFIG:-$project_root/config/application-wsl-local.properties}"
if [[ ! -f "$config_file" ]]; then
    printf 'Local configuration missing: %s\nCopy the .example file and configure the project account.\n' "$config_file" >&2
    exit 1
fi
config_file="$(realpath -- "$config_file")"
export SPRING_CONFIG_ADDITIONAL_LOCATION="file:$config_file"
cd -- "$project_root"
case "${1:-}" in
    "") exec mvn -f "$project_root/backend/pom.xml" spring-boot:run ;;
    --jar) exec java -jar "$project_root/backend/target/mind-canvas-backend-0.1.0.jar" ;;
    *) printf 'Usage: bash scripts/start-backend.sh [--jar]\n' >&2; exit 2 ;;
esac
