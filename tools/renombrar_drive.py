"""
Renombra la música de tu carpeta de Google Drive (vista desde Google Drive para escritorio)
a "Artista - Título.ext", usando tools/correcciones-musica.csv.

Uso:
    python tools/renombrar_drive.py "G:\\Mi unidad\\Música"            -> solo muestra los cambios
    python tools/renombrar_drive.py "G:\\Mi unidad\\Música" --aplicar  -> los hace

- Las PENDIENTES (sin artista) quedan como "Título.ext".
- Drive conserva el mismo archivo (mismo id): Nocturne no pierde estadísticas ni Me gusta.
- Guarda tools/renombrado-deshacer.csv para poder volver atrás con --deshacer.
"""
import csv
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
LIST = os.path.join(HERE, "correcciones-musica.csv")
UNDO = os.path.join(HERE, "renombrado-deshacer.csv")

# Caracteres que Windows no acepta en nombres de archivo.
BAD = {"<": "", ">": "", ":": " -", '"': "", "/": "-", "\\": "-", "|": "-", "?": "", "*": "-"}


def clean(name: str) -> str:
    if "?" in name:  # sin el "?" final, el "¿" queda raro
        name = name.replace("¿", "")
    for k, v in BAD.items():
        name = name.replace(k, v)
    name = " ".join(name.split()).strip(" .")
    return name[:180]


def load_list():
    with open(LIST, encoding="utf-8-sig", newline="") as f:
        rows = list(csv.reader(f, delimiter=";"))
    head = [h.strip().lower() for h in rows[0]]
    i_file = head.index("archivo en drive")
    i_title = next(i for i, h in enumerate(head) if h.startswith("t") and "tulo" in h)
    i_artist = head.index("artista")
    return [(r[i_file], r[i_title].strip(), r[i_artist].strip()) for r in rows[1:] if len(r) > i_artist]


def main():
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    apply = "--aplicar" in sys.argv
    undo = "--deshacer" in sys.argv
    if not args or not os.path.isdir(args[0]):
        print('Indica la carpeta, por ejemplo: python tools/renombrar_drive.py "G:\\Mi unidad\\Música"')
        sys.exit(1)
    root = args[0]

    # Todos los archivos de la carpeta (y subcarpetas), por nombre.
    where = {}
    for dirpath, _, files in os.walk(root):
        for name in files:
            where.setdefault(name, []).append(dirpath)

    if undo:
        with open(UNDO, encoding="utf-8-sig", newline="") as f:
            pairs = [(r[0], r[1], r[2]) for r in csv.reader(f, delimiter=";")]
        for folder, old, new in reversed(pairs):  # al revés: deshace también los cambios encadenados
            src, dst = os.path.join(folder, new), os.path.join(folder, old)
            if os.path.exists(src) and not os.path.exists(dst):
                os.rename(src, dst)
        os.remove(UNDO)
        print(f"Deshecho: {len(pairs)} archivos vuelven a su nombre original.")
        return

    plan, missing, same = [], [], 0
    taken = {(d, n.lower()) for n, ds in where.items() for d in ds}
    for old, title, artist in load_list():
        folders = where.get(old)
        if not folders:
            missing.append(old)
            continue
        ext = os.path.splitext(old)[1]
        new = clean(f"{artist} - {title}" if artist else title) + ext
        for folder in folders:
            if new == old:
                same += 1
                continue
            # Su propio nombre actual no cuenta (Windows no distingue mayúsculas: "mágico" = "Mágico").
            taken.discard((folder, old.lower()))
            final, n = new, 2
            while (folder, final.lower()) in taken:  # ya existe otro con ese nombre: "(2)", "(3)"…
                final = f"{os.path.splitext(new)[0]} ({n}){ext}"
                n += 1
            taken.add((folder, final.lower()))
            if final == old:
                same += 1
                continue
            plan.append((folder, old, final))

    for folder, old, new in plan:
        print(f"  {old}\n    -> {new}")
    print(f"\n{len(plan)} para renombrar, {same} ya estaban bien, {len(missing)} no encontrados en la carpeta.")
    for m in missing[:10]:
        print("  no encontrado:", m)

    if not apply:
        print('\nNo se cambió nada. Para hacerlo de verdad, agrega --aplicar al final.')
        return
    done = []
    for folder, old, new in plan:
        try:
            tmp = os.path.join(folder, new + ".renombrando")
            os.rename(os.path.join(folder, old), tmp)  # paso intermedio: sirve si solo cambian mayúsculas
            os.rename(tmp, os.path.join(folder, new))
            done.append((folder, old, new))
        except OSError as e:
            print("  ERROR con", old, "->", e)
    # Se suma a lo anterior: --deshacer vuelve hasta los nombres originales.
    with open(UNDO, "a", encoding="utf-8-sig" if not os.path.exists(UNDO) else "utf-8", newline="") as f:
        csv.writer(f, delimiter=";").writerows(done)
    print(f"\nListo: {len(done)} renombrados. Google Drive para escritorio los sincroniza solo.")
    print("Para volver atrás: agrega --deshacer en vez de --aplicar.")


if __name__ == "__main__":
    main()
