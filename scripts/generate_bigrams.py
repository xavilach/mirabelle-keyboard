# /// script
# requires-python = ">=3.11"
# dependencies = []
# ///
"""Builds app/src/main/res/raw/{en,fr}_next.txt: a second-order Markov chain over words.

For each word, and each pair of words ("<s>" = the start of a sentence or line), it keeps
the words that most often follow it, counted in Tatoeba's sentences (short everyday sentences, CC BY 2.0 FR).
Only words of the generated dictionaries count, hyphenated ones ("est-ce") whole; a number, a
symbol or an unknown word breaks the chain. It restarts after . ! ? and at each new line or
sentence, so it never looks across sentences.

Line format:  prev<TAB>total ... where prev is one word or two words separated by a space:
              prev<TAB>total<TAB>next1 count1 next2 count2 ...   (most frequent first)

Run after generate_dictionaries.py. Offline use: --corpus en=path.txt --corpus fr=path.txt
(one sentence or line per line) instead of downloading Tatoeba.
"""
import argparse
import bz2
import re
import sys
import urllib.request
from collections import Counter, defaultdict
from contextlib import ExitStack
from pathlib import Path

RAW_DIR = Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "res" / "raw"
TATOEBA = "https://downloads.tatoeba.org/exports/per_language/{code}/{code}_sentences.tsv.bz2"
CODES = {"en": "eng", "fr": "fra"}

TOP_NEXT = 24          # next words kept per word
MIN_COUNT = 2          # a pair seen once is noise
MIN_TOTAL = 5          # words seen fewer times as context are left out
TOP_NEXT_2 = 8         # next words kept per pair of words ("seven eight")
MIN_COUNT_2 = 3
MIN_TOTAL_2 = 12
START = "<s>"
HOLDOUT_EVERY = 50     # with --holdout: every 50th sentence is set aside for testing

ELISIONS = (
    "l'", "d'", "j'", "n'", "s'", "m'", "t'", "c'", "qu'", "jusqu'", "lorsqu'", "puisqu'",
    "quoiqu'",
)
LETTERS = "[a-zà-öø-ÿœæ]+"
# In order: anything holding a digit ("3", "3rd", "20:30", "1,000"), a word with its inner
# apostrophes and hyphens, a sentence end, any other mark but the comma.
TOKEN = re.compile(
    rf"(?P<number>\w*\d\w*(?:[.,:]\d+)*)|(?P<word>{LETTERS}(?:['-]{LETTERS})*'?)|(?P<end>[.!?…]+)|[^\s,]",
    re.IGNORECASE,
)
# Marks that may open a sentence (NextWordModel.OPENERS): it still starts after them.
OPENERS = "\"'«»“”(-–—"


def load_words(lang: str) -> set[str]:
    words = set()
    with (RAW_DIR / f"{lang}_words.txt").open(encoding="utf-8") as f:
        for line in f:
            w = line.split("\t", 1)[0].strip().lower()
            if w:
                words.add(w)
    return words


def sentences(lang: str, corpus: str | None):
    if corpus:
        with open(corpus, encoding="utf-8") as f:
            yield from f
        return
    url = TATOEBA.format(code=CODES[lang])
    print(f"downloading {url}", file=sys.stderr)
    with urllib.request.urlopen(url, timeout=120) as r, bz2.open(r, mode="rt", encoding="utf-8") as stream:
        for line in stream:
            parts = line.rstrip("\r\n").split("\t")
            if len(parts) >= 3:
                yield parts[2]


def word_tokens(t: str, words: set[str], lang: str):
    """The dictionary words `t` is made of; None for a part that is not one."""
    if t in words or (lang == "en" and t == "i"):
        yield t
        return
    if lang == "fr":
        cut = next((e for e in ELISIONS if t.startswith(e) and len(t) > len(e)), None)
        if cut:
            yield cut
            yield from word_tokens(t[len(cut):], words, lang)
            return
    # A hyphenated word the dictionary lacks: its longest start that is a word, then the rest.
    parts = t.split("-")
    if len(parts) == 1:
        yield None
        return
    size = next((n for n in range(len(parts) - 1, 0, -1) if "-".join(parts[:n]) in words), 1)
    yield from word_tokens("-".join(parts[:size]), words, lang)
    yield from word_tokens("-".join(parts[size:]), words, lang)


def tokens(text: str, words: set[str], lang: str):
    """Words of the dictionary, lower case; None for anything else; "." for a sentence end.

    Only a space, a comma or the hyphen of an unlisted compound joins two words, as in
    NextWordModel.contextOf: a number or another mark between them is a None.
    """
    text = text.replace("’", "'").replace("‘", "'").replace("\u2010", "-").replace("\u2011", "-")
    start = True
    for m in TOKEN.finditer(text):
        if m["end"]:
            yield "."
            start = True
        elif m["word"]:
            yield from word_tokens(m["word"].lower(), words, lang)
            start = False
        elif not (start and m[0] in OPENERS):
            yield None
            start = False


def build(lang: str, corpus: str | None, holdout: Path | None) -> None:
    words = load_words(lang)
    pairs: dict[str, Counter] = defaultdict(Counter)
    with ExitStack() as stack:
        held = None
        if holdout:
            holdout.mkdir(parents=True, exist_ok=True)
            held = stack.enter_context((holdout / f"{lang}.test").open("w", encoding="utf-8"))
        for i, sentence in enumerate(sentences(lang, corpus)):
            if held and i % HOLDOUT_EVERY == 0:
                # Kept out of the counts, for ContextModelTest to measure on.
                held.write(sentence.strip() + "\n")
                continue
            prev2, prev = None, START
            for t in tokens(sentence, words, lang):
                if t == ".":
                    prev2, prev = None, START
                    continue
                if t is None:
                    prev2, prev = None, None  # unknown word: no context until the next known one
                    continue
                if prev is not None:
                    pairs[prev][t] += 1
                    if prev2 is not None:
                        pairs[f"{prev2} {prev}"][t] += 1
                prev2, prev = prev, t

    out = RAW_DIR / f"{lang}_next.txt"
    lines = 0
    totals = {p: sum(c.values()) for p, c in pairs.items()}
    with out.open("w", encoding="utf-8") as f:
        for prev in sorted(pairs, key=lambda p: (-totals[p], p)):
            counter = pairs[prev]
            total = totals[prev]
            two_words = " " in prev
            if total < (MIN_TOTAL_2 if two_words else MIN_TOTAL):
                continue
            # Elision fragments ("l'") are context only, never offered as a next word.
            keep, least = (TOP_NEXT_2, MIN_COUNT_2) if two_words else (TOP_NEXT, MIN_COUNT)
            best = [(w, c) for w, c in counter.most_common() if c >= least and not w.endswith("'")][:keep]
            if not best:
                continue
            f.write(f"{prev}\t{total}\t" + " ".join(f"{w} {c}" for w, c in best) + "\n")
            lines += 1
    size = out.stat().st_size / 1e6
    print(f"{lang}: {lines} contexts, {size:.1f} MB -> {out}", file=sys.stderr)


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--corpus", action="append", default=[], help="lang=path, one sentence per line")
    ap.add_argument("--holdout", type=Path, help="write held-out sentences to DIR/{lang}.test")
    args = ap.parse_args()
    corpora: dict[str, str] = {}
    for item in args.corpus:
        if "=" not in item:
            ap.error(f"--corpus expects lang=path, got {item!r}")
        lang_key, path = item.split("=", 1)
        if lang_key not in CODES:
            ap.error(f"--corpus language must be one of {sorted(CODES)}, got {lang_key!r}")
        corpora[lang_key] = path
    for lang in ("en", "fr"):
        build(lang, corpora.get(lang), args.holdout)


if __name__ == "__main__":
    main()
