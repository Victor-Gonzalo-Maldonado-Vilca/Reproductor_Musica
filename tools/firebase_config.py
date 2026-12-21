"""
Crea firebase.properties (en la raíz del proyecto) a partir del google-services.json que descargas de Firebase.

Uso:
    python tools/firebase_config.py "C:\\ruta\\google-services.json"

Firebase → Configuración del proyecto → Tus apps → Android → "google-services.json".
El archivo resultante está en .gitignore: no se sube a GitHub.
"""
import json
import os
import sys

if len(sys.argv) < 2 or not os.path.isfile(sys.argv[1]):
    print('Indica la ruta del google-services.json, por ejemplo: python tools/firebase_config.py "C:\\\\Descargas\\\\google-services.json"')
    sys.exit(1)

with open(sys.argv[1], encoding="utf-8") as f:
    data = json.load(f)

client = next(
    (c for c in data["client"] if c["client_info"]["android_client_info"]["package_name"] == "com.mimusica.app"),
    data["client"][0],
)
values = {
    "FIREBASE_PROJECT_ID": data["project_info"]["project_id"],
    "FIREBASE_APP_ID": client["client_info"]["mobilesdk_app_id"],
    "FIREBASE_API_KEY": client["api_key"][0]["current_key"],
}
root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
out = os.path.join(root, "firebase.properties")
with open(out, "w", encoding="utf-8") as f:
    for k, v in values.items():
        f.write(f"{k}={v}\n")
print("Listo:", out)
print("Proyecto:", values["FIREBASE_PROJECT_ID"])
