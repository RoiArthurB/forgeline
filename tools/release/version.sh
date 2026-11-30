#!/usr/bin/env bash
set -euo pipefail

tag="${1:?usage: version.sh vX.Y.Z}"
if [[ ! "$tag" =~ ^v([0-9]+)\.([0-9]+)\.([0-9]+)$ ]]; then
    echo "::error::$tag isn't a vX.Y.Z tag: see docs/RELEASING.md" >&2
    exit 1
fi
major=$((10#${BASH_REMATCH[1]}))
minor=$((10#${BASH_REMATCH[2]}))
patch=$((10#${BASH_REMATCH[3]}))
if ((minor > 99 || patch > 99)); then
    echo "::error::$tag has a minor or patch number above 99, which the version code can't hold: see tools/release/version.sh" >&2
    exit 1
fi

echo "versionName=${tag#v}"
echo "versionCode=$((major * 10000 + minor * 100 + patch))"
