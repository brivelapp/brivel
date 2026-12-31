#!/usr/bin/env python3
"""
Sube un AAB a un canal de Google Play con la API de Android Publisher.

Se usa desde el CI (trabajo `play` de .github/workflows/build.yml) y también a mano. No usa ninguna acción de
terceros a propósito: el repo es público y la credencial que maneja puede publicar en nombre de la cuenta.

    PLAY_SERVICE_ACCOUNT_JSON="$(cat cuenta.json)" python3 scripts/subir-a-play.py app-release.aab --canal alpha

Con `--comprobar` no toca la red: solo valida el AAB y la credencial. El CI lo ejecuta en cada rama, para que un
fallo del script no aparezca por primera vez el día que se sube a master.
"""
import argparse
import json
import os
import sys
import zipfile

PAQUETE = "app.brivel"
BASE = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/" + PAQUETE
SUBIDA = "https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/" + PAQUETE
ALCANCE = "https://www.googleapis.com/auth/androidpublisher"


def credencial():
    """La cuenta de servicio, de PLAY_SERVICE_ACCOUNT_JSON; falla con un motivo claro si no está o está mal."""
    bruto = os.environ.get("PLAY_SERVICE_ACCOUNT_JSON", "").strip()
    if not bruto:
        sys.exit("Falta PLAY_SERVICE_ACCOUNT_JSON: el JSON de la cuenta de servicio de Google Cloud.")
    try:
        datos = json.loads(bruto)
    except json.JSONDecodeError as e:
        sys.exit(f"PLAY_SERVICE_ACCOUNT_JSON no es un JSON válido: {e}")
    faltan = [c for c in ("type", "client_email", "private_key", "token_uri") if c not in datos]
    if faltan:
        sys.exit(f"A PLAY_SERVICE_ACCOUNT_JSON le faltan campos: {', '.join(faltan)}")
    return datos


def comprobar_aab(ruta):
    """Que sea un AAB de verdad y no un APK ni un zip cualquiera: Play devuelve un error poco claro si no lo es."""
    if not os.path.isfile(ruta):
        sys.exit(f"No existe el archivo {ruta}")
    try:
        with zipfile.ZipFile(ruta) as z:
            nombres = z.namelist()
    except zipfile.BadZipFile:
        sys.exit(f"{ruta} no es un paquete válido (ni siquiera es un zip)")
    if "BundleConfig.pb" not in nombres:
        sys.exit(f"{ruta} no parece un AAB: no trae BundleConfig.pb. ¿Es un APK?")
    return os.path.getsize(ruta)


def sesion(datos):
    from google.oauth2 import service_account  # solo cuando hace falta: `--comprobar` no necesita la librería
    import google.auth.transport.requests
    import requests

    cred = service_account.Credentials.from_service_account_info(datos, scopes=[ALCANCE])
    cred.refresh(google.auth.transport.requests.Request())
    s = requests.Session()
    s.headers["Authorization"] = f"Bearer {cred.token}"
    return s


def pedir(s, metodo, url, **kwargs):
    """Una llamada a la API; si falla, enseña el motivo que da Google, que es lo único que explica el fallo."""
    r = s.request(metodo, url, timeout=600, **kwargs)
    if not r.ok:
        sys.exit(f"{metodo} {url.split('/v3/')[-1]} → {r.status_code}: {r.text[:1000]}")
    return r.json() if r.content else {}


def main():
    p = argparse.ArgumentParser(description="Sube un AAB a un canal de Google Play")
    p.add_argument("aab")
    p.add_argument("--canal", default="alpha", help="canal de Play: alpha (prueba cerrada), internal, beta, production")
    p.add_argument("--notas", default="", help="notas de la versión en español; sin ellas, la versión va sin notas")
    p.add_argument("--borrador", action="store_true", help="la deja en borrador, para lanzarla a mano en Play Console: lo único que "
                   "Google admite hasta la primera versión publicada")
    p.add_argument("--comprobar", action="store_true", help="valida el AAB y la credencial sin tocar la red")
    a = p.parse_args()

    tam = comprobar_aab(a.aab)
    datos = credencial()
    print(f"AAB {a.aab}: {tam / 1e6:.1f} MB · canal {a.canal} · cuenta {datos['client_email']}")
    if a.comprobar:
        return

    s = sesion(datos)
    edicion = pedir(s, "POST", f"{BASE}/edits")["id"]
    try:
        with open(a.aab, "rb") as f:
            subido = pedir(s, "POST", f"{SUBIDA}/edits/{edicion}/bundles?uploadType=media", data=f,
                           headers={"Content-Type": "application/octet-stream"})
        codigo = subido["versionCode"]
        version = {"versionCodes": [str(codigo)], "status": "draft" if a.borrador else "completed"}
        if a.notas:
            version["releaseNotes"] = [{"language": "es-ES", "text": a.notas[:500]}]
        pedir(s, "PUT", f"{BASE}/edits/{edicion}/tracks/{a.canal}", json={"track": a.canal, "releases": [version]})
        pedir(s, "POST", f"{BASE}/edits/{edicion}:commit")
    except SystemExit as e:
        s.delete(f"{BASE}/edits/{edicion}", timeout=60)  # sin borrarla, la edición abierta bloquea la siguiente subida
        # Hasta que la primera versión se lanza a mano en Play Console, Google no admite otra cosa (comprobado el
        # 2026-12-28 con `edits:validate`). No es un fallo del CI, y subirla como borrador pisaría el que ya hay
        if "on draft app" in str(e):
            print("::warning::Google Play sin actualizar: lanza a mano la primera versión del canal en Play Console")
            return
        raise
    print(f"Subida la versión {codigo} al canal {a.canal}" + (", en borrador" if a.borrador else ""))


if __name__ == "__main__":
    main()
