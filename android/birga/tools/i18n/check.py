"""Every tr() key of the app (the Uzbek text), and a check that ru.tsv and en.tsv translate them all.

Run from android/birga before a build, and after changing any text in the code:

    python3 tools/i18n/check.py . --check      missing, unused, duplicate, placeholder or plural problems; exit 1 on one
    python3 tools/i18n/check.py . --todo ru    the keys ru.tsv lacks, as lines to translate and add to the file
    python3 tools/i18n/check.py .              list every key

A text that changes in the code is a new key: its old translation shows up as "unused" and the new
one as "missing". Copy the line, fix the key, translate the change.
"""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(__file__))
from kotlin_strings import callee, unescape, walk  # noqa: E402


def escape(text):
    return text.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")


def keys(root):
    found, dynamic = {}, []
    base = os.path.join(root, "app/src/main/java/uz/famillyapp")
    for d, _, names in os.walk(base):
        for name in sorted(names):
            if not name.endswith(".kt") or name == "L.kt":
                continue
            path = os.path.join(d, name)
            src = open(path, encoding="utf-8").read()

            def on_literal(lit, whole):
                for kind, value in lit.parts:
                    if kind == "e":
                        walk(value, on_literal)
                fn, _ = callee(whole, lit.start)
                before = whole[max(0, lit.start - 40):lit.start]
                if fn == "tr" and re.search(r"\btr\(\s*$", before):
                    if any(k != "t" for k, _ in lit.parts):
                        dynamic.append((path, lit.key_raw()))
                    found.setdefault(unescape(lit.key_raw()), os.path.relpath(path, base))
                return ""

            walk(src, on_literal)
            for m in re.finditer(r"\btr\(\s*([^\"\s)][^,)]*)", src):
                dynamic.append((os.path.relpath(path, base), "tr(" + m.group(1)))
    return found, dynamic


def read_tsv(path):
    out = {}
    if not os.path.exists(path):
        return out
    for line in open(path, encoding="utf-8").read().split("\n"):
        if not line or line.startswith("#") or "\t" not in line:
            continue
        k, v = line.split("\t", 1)
        un = lambda t: re.sub(r"\\(.)", lambda m: {"n": "\n", "t": "\t", "\\": "\\"}.get(m.group(1), "\\" + m.group(1)), t)
        out[un(k)] = un(v)
    return out


def placeholders(text):
    return sorted(set(re.findall(r"\{(\d+)\}", text)) | set(re.findall(r"\{(\d+)\|", text)))


def main():
    root = sys.argv[1]
    found, dynamic = keys(root)
    assets = os.path.join(root, "app/src/main/assets/i18n")
    if "--check" in sys.argv:
        problems = 0
        for path, expr in dynamic:
            if expr.startswith("tr("):
                print("not a literal:", path, expr[:80])
        for lang in ("ru", "en"):
            table = read_tsv(os.path.join(assets, lang + ".tsv"))
            missing = [k for k in found if k not in table]
            unused = [k for k in table if k not in found]
            wrong = [k for k in found if k in table and placeholders(k) != [p for p in placeholders(table[k])]]
            forms = {"ru": 4, "en": 3}[lang]
            plural = [k for k in table if any(len(m.split("|")) != forms for m in re.findall(r"\{\d+\|[^{}]*\}", table[k]))]
            lines = [l.split("\t", 1)[0] for l in open(os.path.join(assets, lang + ".tsv"), encoding="utf-8").read().split("\n") if "\t" in l and not l.startswith("#")]
            twice = sorted({k for k in lines if lines.count(k) > 1})
            print("%s: %d keys, %d missing, %d unused, %d placeholder mismatches, %d bad plurals, %d duplicates" % (lang, len(found), len(missing), len(unused), len(wrong), len(plural), len(twice)))
            for k in unused[:30]:
                print("   unused", repr(k)[:100])
            for k in twice[:30]:
                print("   duplicate", repr(k)[:100])
            for k in missing[:30]:
                print("   missing", repr(k)[:100], "(" + found[k] + ")")
            for k in wrong[:30]:
                print("   placeholders", repr(k)[:80], "->", repr(table[k])[:80])
            for k in plural[:10]:
                print("   plural", repr(table[k])[:80])
            problems += len(missing) + len(wrong) + len(plural) + len(twice) + len(unused)
        sys.exit(1 if problems else 0)
    if "--todo" in sys.argv:
        lang = sys.argv[sys.argv.index("--todo") + 1]
        table = read_tsv(os.path.join(assets, lang + ".tsv"))
        for k, where in sorted(found.items(), key=lambda kv: (kv[1], kv[0])):
            if k not in table:
                print(escape(k) + "\t#" + where)
        return
    for k in sorted(found):
        print(escape(k))


if __name__ == "__main__":
    main()
