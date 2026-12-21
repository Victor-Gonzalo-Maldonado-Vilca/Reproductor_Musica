"""
Corrige título y artista DENTRO de los archivos de música del teléfono (por cable, con adb),
usando tools/correcciones-telefono.csv. El nombre del archivo no cambia: Android lo sigue
considerando la misma canción y Nocturne conserva estadísticas, Me gusta y playlists.

Uso:
    python tools/corregir_telefono.py --prueba ID     -> solo una canción (IdTelefono)
    python tools/corregir_telefono.py --todas         -> todas las que cambian
    python tools/corregir_telefono.py --restaurar     -> devuelve los originales del respaldo

Antes de tocar cada archivo guarda el original en tools/respaldo-telefono/.
"""
import csv
import os
import subprocess
import sys

from mutagen.easyid3 import EasyID3
from mutagen.easymp4 import EasyMP4
from mutagen.id3 import ID3NoHeaderError

HERE = os.path.dirname(os.path.abspath(__file__))
LIST = os.path.join(HERE, "correcciones-telefono.csv")
BACKUP = os.path.join(HERE, "respaldo-telefono")
WORK = os.path.join(HERE, "respaldo-telefono", "_trabajo")
ADB = os.path.join(os.environ["LOCALAPPDATA"], "Android", "Sdk", "platform-tools", "adb.exe")
PHONE = os.environ.get("NOCTURNE_PHONE", "ZY22MWNF94")
STORAGE = "/sdcard/"


def adb(*args, timeout=120):
    r = subprocess.run([ADB, "-s", PHONE, *args], capture_output=True, timeout=timeout)
    if r.returncode != 0:
        raise RuntimeError((r.stderr or r.stdout).decode("utf-8", "replace").strip())
    return r.stdout.decode("utf-8", "replace")


def load():
    with open(LIST, encoding="utf-8-sig", newline="") as f:
        rows = list(csv.DictReader(f, delimiter=";"))
    return rows


def needs_change(r):
    return r["Título nuevo"] != r["Título actual"] or r["Artista nuevo"] != r["Artista actual"]


def real_kind(path):
    """Formato real por dentro: hay M4A con nombre ".mp3" (descargas de YouTube)."""
    with open(path, "rb") as f:
        head = f.read(12)
    return ".m4a" if head[4:8] == b"ftyp" else ".mp3"


def tag(path, title, artist):
    ext = real_kind(path)
    if ext == ".mp3":
        try:
            t = EasyID3(path)
        except ID3NoHeaderError:
            t = EasyID3()
            t.save(path)
            t = EasyID3(path)
    elif ext in (".m4a", ".mp4", ".aac"):
        t = EasyMP4(path)
    else:
        raise RuntimeError(f"formato no soportado: {ext}")
    t["title"] = title
    if artist:
        t["artist"] = artist
    t.save()
    if ext == ".mp3":
        uniform_text(path)


def uniform_text(path):
    """
    Todos los textos en UTF-16 (ID3 v2.3, lo que Android lee siempre bien) y sin la etiqueta vieja ID3v1. Si un archivo mezcla textos Latin-1 con
    UTF-8/UTF-16, Android adivina mal la codificación y muestra "CorazÃ³n" en vez de "Corazón".
    """
    from mutagen.id3 import ID3, Encoding
    t = ID3(path)
    for frame in t.values():
        if hasattr(frame, "encoding"):
            frame.encoding = Encoding.UTF16
    t.update_to_v23()
    t.save(path, v1=0, v2_version=3)


def fix(r):
    remote = STORAGE + r["Archivo"]
    name = os.path.basename(r["Archivo"])
    original = os.path.join(BACKUP, r["IdTelefono"] + "_" + name)
    work = os.path.join(WORK, name)
    if not os.path.exists(original):  # el respaldo es siempre el archivo tal como estaba antes
        adb("pull", remote, original)
    import shutil
    shutil.copyfile(original, work)  # se parte siempre del original, nunca de un intento anterior
    tag(work, r["Título nuevo"], r["Artista nuevo"])
    adb("push", work, remote)
    os.remove(work)
    scan(remote)


def scan(remote):
    """Pide a Android que vuelva a leer el archivo (si no, la biblioteca sigue mostrando lo viejo)."""
    path = "/storage/emulated/0/" + remote[len(STORAGE):]
    quoted = '"' + ("file://" + path).replace("\\", "\\\\").replace('"', '\\"').replace("$", "\\$").replace("`", "\\`") + '"'
    adb("shell", f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d {quoted}")


def main():
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    os.makedirs(WORK, exist_ok=True)
    rows = load()
    if "--restaurar" in sys.argv:
        by_id = {r["IdTelefono"]: r for r in rows}
        n = 0
        for f in sorted(os.listdir(BACKUP)):
            rid = f.split("_", 1)[0]
            if rid in by_id:
                adb("push", os.path.join(BACKUP, f), STORAGE + by_id[rid]["Archivo"])
                scan(STORAGE + by_id[rid]["Archivo"])
                n += 1
        print(f"Restaurados {n} archivos originales.")
        return
    if "--releer" in sys.argv:  # solo pide a Android que vuelva a leer los archivos de la lista
        for r in rows:
            scan(STORAGE + r["Archivo"])
        print(f"Pedido releer {len(rows)} archivos.")
        return
    if "--prueba" in sys.argv:
        ids = set(sys.argv[sys.argv.index("--prueba") + 1].split(","))
        todo = [r for r in rows if r["IdTelefono"] in ids]
    elif "--todas" in sys.argv:
        todo = [r for r in rows if needs_change(r)]
    else:
        print(__doc__)
        return
    errors = 0
    for i, r in enumerate(todo, 1):
        try:
            fix(r)
            print(f"[{i}/{len(todo)}] {r['Artista nuevo'] or '(pendiente)'} - {r['Título nuevo']}")
        except Exception as e:  # noqa: BLE001 — se informa y se sigue con las demás
            errors += 1
            print(f"[{i}/{len(todo)}] ERROR {r['Archivo']}: {e}")
    print(f"\nListo: {len(todo) - errors} corregidas, {errors} con error. Respaldo en {BACKUP}")


if __name__ == "__main__":
    main()
