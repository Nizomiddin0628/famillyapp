"""A small Kotlin lexer for the i18n tools: finds regular string literals (with ${} and $name
templates, nested), skipping comments, char literals and raw strings."""
import re

IDENT = re.compile(r"[A-Za-z_][A-Za-z0-9_]*")


class Lit:
    def __init__(self, start, end, parts):
        self.start, self.end, self.parts = start, end, parts  # parts: ("t", raw) | ("e", src) | ("v", name)

    def static(self):
        return unescape("".join(p[1] for p in self.parts if p[0] == "t"))

    def key_raw(self):
        out, n = [], 0
        for kind, value in self.parts:
            if kind == "t":
                out.append(value)
            else:
                out.append("{%d}" % n)
                n += 1
        return "".join(out)


def unescape(raw):
    out, i = [], 0
    while i < len(raw):
        c = raw[i]
        if c == "\\" and i + 1 < len(raw):
            n = raw[i + 1]
            if n == "u":
                out.append(chr(int(raw[i + 2:i + 6], 16)))
                i += 6
                continue
            out.append({"n": "\n", "t": "\t", "r": "\r", "b": "\b", "\\": "\\", '"': '"', "'": "'", "$": "$"}.get(n, n))
            i += 2
        else:
            out.append(c)
            i += 1
    return "".join(out)


def skip_comment_or_quote(src, i):
    """If a comment, char literal or raw string starts at i, the index after it; else None."""
    if src.startswith("//", i):
        j = src.find("\n", i)
        return len(src) if j < 0 else j
    if src.startswith("/*", i):
        depth, j = 0, i
        while j < len(src):
            if src.startswith("/*", j):
                depth += 1
                j += 2
            elif src.startswith("*/", j):
                depth -= 1
                j += 2
                if depth == 0:
                    return j
            else:
                j += 1
        return len(src)
    if src.startswith('"""', i):
        j = src.find('"""', i + 3)
        j = len(src) if j < 0 else j + 3
        while j < len(src) and src[j] == '"':
            j += 1
        return j
    if src[i] == "'":
        j = i + 1
        if j < len(src) and src[j] == "\\":
            j += 2
            while j < len(src) and src[j] != "'":
                j += 1
            return j + 1
        k = src.find("'", j)
        if 0 < k - j <= 2:
            return k + 1
    return None


def match_brace(src, i):
    """src[i] == '{': the index of the matching '}'."""
    depth, j = 0, i
    while j < len(src):
        skip = skip_comment_or_quote(src, j)
        if skip is not None:
            j = skip
            continue
        c = src[j]
        if c == '"':
            _, j = parse_string(src, j)
            continue
        if c == "{":
            depth += 1
        elif c == "}":
            depth -= 1
            if depth == 0:
                return j
        j += 1
    raise ValueError("unbalanced brace at %d" % i)


def parse_string(src, i):
    """src[i] == '"' (not a raw string): the literal and the index after it."""
    j, parts, buf = i + 1, [], []
    while True:
        c = src[j]
        if c == "\\":
            buf.append(src[j:j + 2])
            j += 2
        elif c == '"':
            break
        elif c == "$" and src[j + 1] == "{":
            if buf:
                parts.append(("t", "".join(buf)))
                buf = []
            k = match_brace(src, j + 1)
            parts.append(("e", src[j + 2:k]))
            j = k + 1
        elif c == "$" and (src[j + 1].isalpha() or src[j + 1] == "_"):
            if buf:
                parts.append(("t", "".join(buf)))
                buf = []
            name = IDENT.match(src, j + 1).group(0)
            parts.append(("v", name))
            j += 1 + len(name)
        else:
            buf.append(c)
            j += 1
    if buf:
        parts.append(("t", "".join(buf)))
    return Lit(i, j + 1, parts), j + 1


def walk(src, on_literal):
    """Copies src, giving each top-level string literal to on_literal(lit, src) -> replacement text."""
    out, i = [], 0
    while i < len(src):
        skip = skip_comment_or_quote(src, i)
        if skip is not None:
            out.append(src[i:skip])
            i = skip
            continue
        if src[i] == '"':
            lit, j = parse_string(src, i)
            out.append(on_literal(lit, src))
            i = j
            continue
        out.append(src[i])
        i += 1
    return "".join(out)


def callee(src, i):
    """The function whose argument list the position i is in ("Journal.add", "Ui.label", "") and whether it is an annotation."""
    depth, j = 0, i - 1
    while j >= 0:
        c = src[j]
        if c == ")":
            depth += 1
        elif c == "(":
            if depth == 0:
                k = j - 1
                while k >= 0 and src[k] in " \t":
                    k -= 1
                end = k + 1
                while k >= 0 and (src[k].isalnum() or src[k] in "_."):
                    k -= 1
                name = src[k + 1:end]
                return name, (k >= 0 and src[k] == "@")
            depth -= 1
        elif c in "{};" and depth == 0:
            return "", False
        j -= 1
    return "", False
