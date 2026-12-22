#!/usr/bin/env bash
# Publica en el canal público lo que GitHub ya compiló, firmó y comprobó.
#   bash scripts/publicar.sh v0.1.0            desde el ordenador, con la sesión de gh: descarga lo firmado y lo publica
#   bash scripts/publicar.sh v0.1.0 CARPETA    lo usa release.yml, con los archivos ya descargados
set -euo pipefail
export TAG="${1:?Falta el tag, por ejemplo v0.1.0}"
CODIGO=JavierRB35/mis-tomas
CANAL=JavierRB35/mis-tomas-updates
URL_LATEST="https://github.com/$CANAL/releases/latest/download/latest.json"
error() { echo "::error::$1"; exit 1; }
[[ "$TAG" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]] || error "El tag tiene que ser como v0.1.0."
version="${TAG#v}"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

if [ $# -ge 2 ]; then
  canal="$2"
else
  canal="$tmp/canal"
  gh run list --repo "$CODIGO" --workflow release.yml --branch "$TAG" --status success --limit 1 \
    --json databaseId --jq '.[].databaseId' > "$tmp/run.txt"
  run="$(cat "$tmp/run.txt")"
  [ -n "$run" ] || error "GitHub no ha terminado bien «Publicar versión» para $TAG. Míralo en Actions."
  gh run download "$run" --repo "$CODIGO" --name canal --dir "$canal"
fi
apk="$canal/MisTomas-$TAG.apk"
test -s "$apk"
test -s "$canal/latest.json"
PY="$(command -v python3 || true)"
"${PY:-false}" -c '' 2>/dev/null || PY=python # En Windows, python3 puede ser un acceso directo a la tienda.
campo() { "$PY" -c 'import json,sys; sys.stdout.buffer.write(str(json.load(open(sys.argv[1],encoding="utf-8"))[sys.argv[2]]).encode())' "$1" "$2"; }
[ "$(campo "$canal/latest.json" versionName)" = "$version" ] || error "Los archivos no son de la versión $version."
echo "$(campo "$canal/latest.json" sha256)  $apk" | sha256sum --check --quiet || error "La APK no es la que se compiló."

# Nunca se sustituye una versión publicada. Un borrador sí: es un intento que quedó a medias.
gh api --paginate "repos/$CANAL/releases?per_page=100" --jq '.[] | [.id, .draft, .tag_name] | @tsv' > "$tmp/releases.tsv"
# Mayor que todas las que han existido, también las retiradas: un teléfono que tenga una de ellas no
# aceptaría un número menor. También frena un «Re-run» de una versión que ya se quedó vieja.
codigo="$(campo "$canal/latest.json" versionCode)"
gh api --paginate "repos/$CANAL/git/matching-refs/tags/v" --jq '.[].ref' > "$tmp/tags.txt"
nueva="$(sed -nE 's#^refs/tags/v([0-9]+)\.([0-9]+)\.([0-9]+)$#\1 \2 \3#p' "$tmp/tags.txt" |
  awk -v c="$codigo" '$1*10000+$2*100+$3 >= c {n="v"$1"."$2"."$3} END {print n}')"
[ -z "$nueva" ] || error "En el canal ya existe $nueva, igual o más nueva que esta. Publica con un número mayor."
if cut -f2 "$tmp/releases.tsv" | grep -qx false && ! curl -fsSL --max-time 60 -o "$tmp/anterior.json" "$URL_LATEST"; then
  error "Hay versiones publicadas, pero no se encuentra su latest.json. Revisa el canal antes de seguir."
fi
while IFS=$'\t' read -r id borrador nombre; do
  if [ "$borrador" = true ] && [ "$nombre" = "$TAG" ]; then
    gh api -X DELETE "repos/$CANAL/releases/$id"
  fi
done < "$tmp/releases.tsv"

# En borrador los teléfonos no ven nada, así que nunca encuentran una versión a medio subir.
campo "$canal/latest.json" changelog_es > "$tmp/notas.md"
gh release create "$TAG" "$apk" "$canal/latest.json" --repo "$CANAL" --draft \
  --title "Mis Tomas $version" --notes-file "$tmp/notas.md"

gh api --paginate "repos/$CANAL/releases?per_page=100" \
  --jq '.[] | select(.draft and .tag_name == env.TAG) | .id' > "$tmp/borrador.txt"
id="$(cat "$tmp/borrador.txt")"
[[ "$id" =~ ^[0-9]+$ ]] || error "No se encuentra el borrador recién creado."
gh api "repos/$CANAL/releases/$id" \
  --jq '.assets[] | select(.state == "uploaded") | "\(.digest)  \(.name)"' | sort > "$tmp/subidos.txt"
(cd "$canal" && sha256sum -- "MisTomas-$TAG.apk" latest.json | sed -E 's/^([0-9a-f]+) [ *]/sha256:\1  /') | sort > "$tmp/esperados.txt"
diff "$tmp/esperados.txt" "$tmp/subidos.txt" ||
  error "Lo subido no coincide con lo compilado. Se queda en borrador; vuelve a lanzar la publicación."

gh api -X PATCH "repos/$CANAL/releases/$id" -F draft=false -f make_latest=true --jq .html_url

# Como lo haría un teléfono: sin contraseñas y desde la dirección pública.
for intento in 1 2 3 4 5 6 7 8 9 10; do
  if curl -fsSL --max-time 60 -o "$tmp/publicado.json" "$URL_LATEST" && cmp -s "$tmp/publicado.json" "$canal/latest.json"; then
    break
  fi
  [ "$intento" != 10 ] || error "$TAG está publicada, pero la dirección pública no la ofrece (docs/PUBLICAR.md, Si algo falla)."
  sleep 15
done
curl -fsSL --retry 5 --retry-all-errors --max-time 300 -o "$tmp/publicada.apk" "$(campo "$tmp/publicado.json" apkUrl)"
echo "$(campo "$tmp/publicado.json" sha256)  $tmp/publicada.apk" | sha256sum --check --quiet ||
  error "La APK publicada no es la que se compiló (docs/PUBLICAR.md, Si algo falla)."
echo "Publicada la versión $version y comprobada su descarga."
