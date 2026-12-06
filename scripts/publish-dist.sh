#!/usr/bin/env bash
# Commits <dir> as the full content of <branch> and tags it.
#
#   scripts/publish-dist.sh <branch> <tag> <dir>
#
# The branch is an orphan branch (no shared history with main); each release is
# one commit on it. Fails if the tag exists: released artifacts are immutable.
set -euo pipefail

branch=${1:?branch, e.g. dist/python}
tag=${2:?tag, e.g. python-v1.0.0}
dir=$(cd "${3:?directory}" && pwd)
work=$(mktemp -d)
trap 'git worktree remove --force "$work" 2>/dev/null || true' EXIT

if git ls-remote --exit-code --tags origin "refs/tags/$tag" >/dev/null; then
  echo "tag $tag exists already" >&2
  exit 1
fi

if git ls-remote --exit-code --heads origin "$branch" >/dev/null; then
  git fetch -q origin "refs/heads/$branch"
  git worktree add -q --detach "$work" FETCH_HEAD
else
  git worktree add -q --detach "$work"
  git -C "$work" checkout -q --orphan "publish-$tag"
fi

git -C "$work" rm -rqf --ignore-unmatch .
cp -a "$dir"/. "$work"/
git -C "$work" add -A
git -C "$work" \
  -c user.name="github-actions[bot]" \
  -c user.email="41898282+github-actions[bot]@users.noreply.github.com" \
  commit -qm "teashop-orders $tag" -m "Generated from $(git rev-parse HEAD)."
git -C "$work" tag "$tag"
git -C "$work" push -q origin "HEAD:refs/heads/$branch" "refs/tags/$tag"
echo "pushed $branch and $tag"
