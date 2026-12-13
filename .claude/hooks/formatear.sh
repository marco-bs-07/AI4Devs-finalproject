#!/usr/bin/env bash
# PostToolUse (Edit|Write): formatea el archivo editado si el formateador del módulo ya está instalado.
# Silencioso: nunca bloquea ni falla.
input=$(cat)
f=$(jq -r '.tool_input.file_path // empty' <<<"$input")
[[ -z "$f" || ! -f "$f" ]] && exit 0
raiz="${CLAUDE_PROJECT_DIR:-$(git rev-parse --show-toplevel 2>/dev/null)}"
for modulo in bff frontend e2e; do
  dir="$raiz/$modulo"
  if [[ "$f" == "$dir/"* && "$f" =~ \.(ts|js|json|html|scss|css)$ && -x "$dir/node_modules/.bin/prettier" ]]; then
    (cd "$dir" && ./node_modules/.bin/prettier --write --log-level silent "$f") >/dev/null 2>&1 || true
  fi
done
exit 0
