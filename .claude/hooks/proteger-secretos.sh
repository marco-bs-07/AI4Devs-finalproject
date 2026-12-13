#!/usr/bin/env bash
# PreToolUse (Read|Edit|Write|Bash): impide que el agente lea o modifique archivos .env con secretos.
# Permitido: .env.example (plantilla versionada, sin valores) y crear .env copiándolo desde .env.example.
set -euo pipefail
input=$(cat)
tool=$(jq -r '.tool_name' <<<"$input")

deny() {
  jq -n --arg r "$1" '{hookSpecificOutput:{hookEventName:"PreToolUse",permissionDecision:"deny",permissionDecisionReason:$r}}'
  exit 0
}

es_env_secreto() { # $1 = ruta
  local base; base=$(basename -- "$1")
  [[ "$base" =~ ^\.env(\..+)?$ && "$base" != ".env.example" ]]
}

case "$tool" in
  Read|Edit|Write)
    path=$(jq -r '.tool_input.file_path // empty' <<<"$input")
    if [[ -n "$path" ]] && es_env_secreto "$path"; then
      deny "Bloqueado por el harness: '$path' puede contener secretos. Usa .env.example (variables vacías)."
    fi ;;
  Bash)
    cmd=$(jq -r '.tool_input.command // empty' <<<"$input")
    # Se ignora el texto libre de los mensajes de commit/PR (-m "...", --body "...", --title "...")
    if grep -qE '\b(git +commit|gh +(pr|issue) +(create|edit|comment))\b' <<<"$cmd"; then
      cmd=$(perl -0pe 's/(-m|--message|--body|--title|-b|-t)\s+"(?:[^"\\]|\\.)*"//gs; s/(-m|--message|--body|--title|-b|-t)\s+'"'"'[^'"'"']*'"'"'//gs' <<<"$cmd")
    fi
    # Se elimina la copia permitida y las menciones a .env.example antes de buscar .env
    limpio=$(sed -E 's#cp +(\./)?\.env\.example +(\./)?\.env( |$|;|&)#\3#g; s#\.env\.example##g' <<<"$cmd")
    if grep -qE '(^|[^A-Za-z0-9_-])\.env(\.[A-Za-z0-9_-]+)?([^A-Za-z0-9_.-]|$)' <<<"$limpio"; then
      deny "Bloqueado por el harness: el comando referencia un archivo .env con secretos. Solo se permite .env.example o 'cp .env.example .env'."
    fi ;;
esac
exit 0
