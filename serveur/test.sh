#!/usr/bin/env bash
# Teste le serveur avec le Node déjà présent dans VS Code.
cd "$(dirname "$0")"; ELECTRON_RUN_AS_NODE=1 "$LOCALAPPDATA/Programs/Microsoft VS Code/Code.exe" --disable-warning=ExperimentalWarning local.mjs "${1:-test}"
