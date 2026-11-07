#!/usr/bin/env bash
# Recreates the game cache on a fresh checkout. The cache is too big for git, so it lives outside the tree
# and comes from a GitHub release. The source keeps reading .data/cache, which is linked to it here.
#
#   CACHE_REPO   the GitHub repo holding the release (default c1e2007/OpenRune-Server)
#   CACHE_TAG    the release tag (default cache-v1)
#   CACHE_HOME   where the cache lives (default: OpenRune-Cache beside this checkout)
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
CACHE_REPO="${CACHE_REPO:-c1e2007/OpenRune-Server}"
CACHE_TAG="${CACHE_TAG:-cache-v1}"
CACHE_HOME="${CACHE_HOME:-$(dirname "$ROOT")/OpenRune-Cache}"
ARCHIVE="openrune-cache.tar.gz"
LINK="$ROOT/.data/cache"

mkdir -p "$CACHE_HOME" "$ROOT/.data"

if [ ! -d "$CACHE_HOME/LIVE" ] || [ ! -d "$CACHE_HOME/SERVER" ]; then
    work="$(mktemp -d)"
    trap 'rm -rf "$work"' EXIT
    gh release download "$CACHE_TAG" --repo "$CACHE_REPO" --pattern "$ARCHIVE" --dir "$work"
    tar -xzf "$work/$ARCHIVE" -C "$CACHE_HOME"
fi

if [ -e "$LINK" ] || [ -L "$LINK" ]; then
    if [ ! -d "$LINK/LIVE" ]; then
        echo "$LINK exists but has no LIVE cache in it. Move it aside and run this again." >&2
        exit 1
    fi
else
    case "$(uname -s)" in
        MINGW* | MSYS* | CYGWIN*)
            MSYS_NO_PATHCONV=1 cmd /c mklink /J "$(cygpath -w "$LINK")" "$(cygpath -w "$CACHE_HOME")" >/dev/null
            ;;
        *)
            ln -s "$CACHE_HOME" "$LINK"
            ;;
    esac
fi

echo "Cache ready: $CACHE_HOME (linked at .data/cache)"
