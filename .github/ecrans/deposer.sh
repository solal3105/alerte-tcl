#!/usr/bin/env bash
# Dépose les captures de [$1] sur la branche, à la place de celles d'avant, quel que soit l'ordre d'arrivée des machines ;
# GitHub refuse au-delà de 100 Mo.
git config user.name github-actions
git config user.email github-actions@users.noreply.github.com
find "shots/$1" -type f -size +45M -print -delete
mv "shots/$1" /tmp/depot || exit 0
for i in 1 2 3 4 5; do
  git fetch -q origin "$GITHUB_REF_NAME" && git checkout -q -f -B depot FETCH_HEAD
  rm -rf "shots/$1"; mkdir -p shots; cp -R /tmp/depot "shots/$1"
  git add -f "shots/$1" && git commit -q -m "Captures $1 (temporaire)" || exit 0
  git push -q origin "HEAD:$GITHUB_REF_NAME" && exit 0
  sleep 5
done
exit 1
