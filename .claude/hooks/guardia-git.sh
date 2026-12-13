#!/usr/bin/env bash
# PreToolUse (Bash): reglas de git/GitHub del proyecto.
#  - Marco hace los merges: se bloquea 'gh pr merge' y 'git merge' hacia ramas de entrega/main.
#  - Sin force-push ni push a remotos distintos de origin (fork de Marco).
#  - Nunca PRs contra el repo de LIDR.
#  - Recordatorio de tests antes de cada commit.
set -euo pipefail
input=$(cat)
cmd=$(jq -r '.tool_input.command // empty' <<<"$input")

deny() {
  jq -n --arg r "$1" '{hookSpecificOutput:{hookEventName:"PreToolUse",permissionDecision:"deny",permissionDecisionReason:$r}}'
  exit 0
}

if grep -qE '\bgh +pr +merge\b' <<<"$cmd"; then
  deny "Bloqueado por el harness: los merges los hace Marco. Avísale con el enlace del PR."
fi
if grep -qE '\bgit +push\b.*(--force|--force-with-lease| -f\b|\+[A-Za-z])' <<<"$cmd"; then
  deny "Bloqueado por el harness: no se hace force-push."
fi
if grep -qE '\bgit +push +(-[a-zA-Z-]+ +)*([A-Za-z0-9_-]+)' <<<"$cmd"; then
  remoto=$(grep -oE '\bgit +push +(-[a-zA-Z-]+ +)*[A-Za-z0-9_-]+' <<<"$cmd" | awk '{print $NF}')
  if [[ "$remoto" != "origin" ]]; then
    deny "Bloqueado por el harness: solo se hace push a 'origin' (fork marco-bs-07)."
  fi
fi
if grep -qE '\bgh +pr +create\b' <<<"$cmd" && grep -qiE 'LIDR|--base +main\b' <<<"$cmd"; then
  deny "Bloqueado por el harness: los PR van contra la rama de entrega del fork, nunca contra main ni contra LIDR."
fi
if grep -qE '\bgit +merge\b' <<<"$cmd"; then
  rama=$(git branch --show-current 2>/dev/null || true)
  if [[ "$rama" == main || "$rama" == feature/entrega-* || "$rama" == final-project-* ]]; then
    deny "Bloqueado por el harness: no se mergea en '$rama'; eso se hace vía PR y lo aprueba Marco."
  fi
fi
if grep -qE '\bgit +commit\b' <<<"$cmd"; then
  jq -n '{hookSpecificOutput:{hookEventName:"PreToolUse",additionalContext:"Recordatorio del harness: antes de este commit deben haberse ejecutado los tests del módulo tocado y estar en verde (regla de verificación 1 del CLAUDE.md). Si no se ejecutaron, hazlo antes de continuar."}}'
fi
exit 0
