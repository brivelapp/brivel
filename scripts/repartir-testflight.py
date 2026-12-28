#!/usr/bin/env python3
"""
Reparte una compilación ya subida a TestFlight: espera a que Apple la procese, le pone las novedades, la manda a la
revisión beta y la da al grupo externo. Apple avisa a los testers cuando la aprueba.

Lo usa el CI (trabajo `repartir` de .github/workflows/build.yml) y vale a mano, con ASC_KEY_ID, ASC_ISSUER_ID y
ASC_KEY_P8_B64 en el entorno:

    python3 scripts/repartir-testflight.py 372 --notas "$(python3 scripts/novedades.py)"

Se puede repetir sin miedo: lo ya hecho no se hace dos veces. Con `--simular` solo lee y dice qué haría.
"""
import argparse
import base64
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

API = "https://api.appstoreconnect.apple.com/v1/"
APP = "6845247361"
IDIOMA = "es-ES"
# Ya mandada a revisión, o aprobada
EN_MARCHA = {"WAITING_FOR_BETA_REVIEW", "IN_BETA_REVIEW", "BETA_APPROVED", "IN_BETA_TESTING"}


def pedir(metodo, ruta, cuerpo=None, **filtros):
    import jwt  # aquí y no arriba: `--help` y las pruebas no lo necesitan

    ahora = int(time.time())  # uno por llamada: caducan a los 20 minutos y la espera puede durar más
    ficha = jwt.encode({"iss": os.environ["ASC_ISSUER_ID"], "iat": ahora, "exp": ahora + 600, "aud": "appstoreconnect-v1"},
                       base64.b64decode(os.environ["ASC_KEY_P8_B64"]), algorithm="ES256", headers={"kid": os.environ["ASC_KEY_ID"]})
    peticion = urllib.request.Request(
        API + ruta + ("?" + urllib.parse.urlencode(filtros) if filtros else ""), method=metodo,
        data=json.dumps({"data": cuerpo}).encode() if cuerpo is not None else None,
        headers={"Authorization": f"Bearer {ficha}", "Content-Type": "application/json"})
    for intento in range(4):
        try:
            with urllib.request.urlopen(peticion, timeout=60) as r:
                texto = r.read()
                return json.loads(texto) if texto else {}
        except urllib.error.HTTPError as e:
            # Repetir solo lo que no cambia nada: un POST que dio 500 puede haberse aplicado
            if metodo == "GET" and e.code >= 500 and intento < 3:
                time.sleep(10)
                continue
            sys.exit(f"{metodo} {ruta} → {e.code}: {e.read().decode()[:1000]}")
        except urllib.error.URLError as e:
            if metodo != "GET" or intento == 3:
                sys.exit(f"{metodo} {ruta}: {e.reason}")
            time.sleep(10)


def esperar(numero, minutos):
    """La compilación, cuando Apple termina de procesarla (suele tardar entre 5 y 30 minutos)."""
    fin = time.time() + minutos * 60
    while True:
        encontradas = pedir("GET", "builds", **{"filter[app]": APP, "filter[version]": numero})["data"]
        estado = encontradas[0]["attributes"]["processingState"] if encontradas else "sin aparecer"
        if estado == "VALID":
            return encontradas[0]
        if estado in ("FAILED", "INVALID"):
            sys.exit(f"Apple no acepta la compilación {numero}: {estado}. El motivo llega por correo")
        if time.time() > fin:
            sys.exit(f"La compilación {numero} sigue {estado} tras {minutos} min: vuelve a lanzar este trabajo más tarde")
        time.sleep(30)


def ultimas_notas(grupo):
    """Lo que leyó el grupo en su última compilación, para no avisar dos veces de lo mismo."""
    r = pedir("GET", "builds", **{"filter[app]": APP, "filter[betaGroups]": grupo, "sort": "-uploadedDate", "limit": 1,
                                  "include": "betaBuildLocalizations"})
    return next((i["attributes"]["whatsNew"] or "" for i in r.get("included", []) if i["attributes"]["locale"] == IDIOMA), "")


def main():
    p = argparse.ArgumentParser(description="Reparte una compilación de TestFlight a los testers externos")
    p.add_argument("compilacion")
    p.add_argument("--notas", required=True, help="lo que leen los testers en «Qué probar»")
    p.add_argument("--grupo", default="Amigos")
    p.add_argument("--espera", type=int, default=60, help="minutos como mucho hasta que Apple la procese")
    p.add_argument("--simular", action="store_true", help="solo lee y dice qué haría")
    a = p.parse_args()

    build = esperar(a.compilacion, a.espera)["id"]
    grupos = pedir("GET", f"apps/{APP}/betaGroups", limit=50)["data"]
    grupo = next((g["id"] for g in grupos if g["attributes"]["name"] == a.grupo), None)
    if not grupo:
        sys.exit(f"No hay ningún grupo «{a.grupo}» en TestFlight")
    estado = pedir("GET", f"builds/{build}/buildBetaDetail")["data"]["attributes"]["externalBuildState"]
    repetidas = estado not in EN_MARCHA and ultimas_notas(grupo).strip() == a.notas.strip()
    print(f"Compilación {a.compilacion}: {estado}. " + ("Las novedades son las que el grupo ya leyó" if repetidas else "Novedades nuevas"))
    if a.simular:
        return

    # Las notas van siempre, también para el grupo interno, que recibe todas las compilaciones
    textos = pedir("GET", f"builds/{build}/betaBuildLocalizations")["data"]
    texto = next((t["id"] for t in textos if t["attributes"]["locale"] == IDIOMA), None)
    if texto:
        pedir("PATCH", f"betaBuildLocalizations/{texto}",
              {"type": "betaBuildLocalizations", "id": texto, "attributes": {"whatsNew": a.notas}})
    else:
        pedir("POST", "betaBuildLocalizations", {
            "type": "betaBuildLocalizations", "attributes": {"locale": IDIOMA, "whatsNew": a.notas},
            "relationships": {"build": {"data": {"type": "builds", "id": build}}}})
    if repetidas:
        print(f"No se avisa a «{a.grupo}»: para repartirla, añade una entrada a NOVEDADES.md")
        return
    if estado == "MISSING_EXPORT_COMPLIANCE":
        sys.exit("Falta contestar lo del cifrado en App Store Connect (iosApp/project.yml debería declararlo)")

    if estado not in EN_MARCHA:
        pedir("POST", "betaAppReviewSubmissions", {
            "type": "betaAppReviewSubmissions", "relationships": {"build": {"data": {"type": "builds", "id": build}}}})
    pedir("POST", f"betaGroups/{grupo}/relationships/builds", [{"type": "builds", "id": build}])
    print(f"Enviada a revisión y puesta en «{a.grupo}»: Apple avisa a los testers al aprobarla")


if __name__ == "__main__":
    main()
