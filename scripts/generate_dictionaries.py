# /// script
# requires-python = ">=3.11"
# dependencies = [
#   "wordfreq==3.1.1",
# ]
# ///
"""Builds app/src/main/res/raw/{en,fr}_words.txt (word<TAB>score, most frequent first).

wordfreq splits French elisions ("c'est" -> "c", "est"), so its list is full of one-letter
fragments and lacks most elided/hyphenated forms. This script drops the junk and adds the
common forms back explicitly.
"""
import re
import unicodedata
from pathlib import Path
from wordfreq import top_n_list, zipf_frequency

RAW_DIR = Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "res" / "raw"
RAW_DIR.mkdir(parents=True, exist_ok=True)

SIZES = {"en": 40000, "fr": 60000}

# Letters plus inner apostrophes/hyphens only: no digits, symbols or ordinals ("1er", "3d", "°").
VALID = re.compile(r"^[a-zà-öø-ÿœæ]+(?:['’-][a-zà-öø-ÿœæ]+)*$")

# One-letter entries that are real words. Everything else of length 1 is an elision fragment.
SINGLE_OK = {"en": {"a", "i"}, "fr": {"a", "à", "y", "ô"}}

# Fragments left by wordfreq's tokenizer that are not words on their own.
FRAGMENTS = {
    "en": {"don", "isn", "doesn", "didn", "wasn", "couldn", "wouldn", "shouldn", "aren", "weren",
           "hasn", "haven", "hadn", "ll", "ve", "re"},
    "fr": {"aujourd", "hui", "jusqu", "lorsqu", "puisqu", "quelqu", "presqu", "qu"},
}

# Listed by wordfreq but not words a person types in English: they only block a fix of the
# word next to them on the keyboard ("ne" for "me", "nr" for "mr").
NOT_WORDS = {"en": {"ne", "nr"}, "fr": set()}

# Everyday words that look like a misspelling of a far more common one ("ill" for "I'll", "tas"
# for "t'as", "prefect" for "perfect", "utilises" for "utilisés"). The two passes below keep
# them, so Space never changes them, and the script fails if one is missing from the result.
REAL_WORDS = {
    "en": {
        "ill", "id", "wed", "prefect", "urn", "stoop", "veer", "bellow", "hiss",
        "carer", "hoot", "lien", "oof", "putt", "tsar",
    },
    "fr": {
        "quelle", "quelles", "tas", "dune", "lest", "datte", "conter", "cancre", "serrait",
        # present-tense verbs whose participle is more common ("tu utilises", "je publie")
        "abandonnes", "accuses", "associes", "bloques", "coince", "confirmes", "diffuses",
        "engages", "installes", "invites", "localise", "maries", "mentionnes", "nommes",
        "occupes", "organises", "payes", "persuade", "proposes", "publie", "publies", "retires",
        "supprimes", "tires", "traites", "tues", "utilises",
    },
}

EN_CAPITALIZED = {"i": "I", "i'm": "I'm", "i've": "I've", "i'll": "I'll", "i'd": "I'd"}

EXTRA_EN = [
    "don't", "it's", "I'm", "can't", "won't", "didn't", "you're", "we're", "they're", "isn't",
    "doesn't", "wasn't", "aren't", "weren't", "couldn't", "wouldn't", "shouldn't", "haven't",
    "hasn't", "hadn't", "I've", "I'll", "I'd", "you've", "you'll", "you'd", "we've", "we'll",
    "we'd", "they've", "they'll", "they'd", "he's", "she's", "that's", "there's", "what's",
    "who's", "let's", "here's", "where's", "how's",
    # tech vocabulary missing from wordfreq's top list
    "refactor", "refactoring", "uppercase", "lowercase", "qwerty", "azerty", "bepo", "apk",
    "autocorrect", "updater", "mirabelle",
]

EXTRA_FR = [
    # elisions
    "c'est", "c'était", "j'ai", "j'étais", "j'aime", "j'avais", "j'arrive", "j'espère", "j'en",
    "j'y", "n'est", "n'a", "n'ai", "n'y", "n'en", "n'était", "n'importe", "l'on", "l'a", "l'ai",
    "l'est", "d'un", "d'une", "d'accord", "d'abord", "d'ailleurs", "d'autres", "d'être", "d'avoir",
    "d'ici", "qu'il", "qu'elle", "qu'on", "qu'ils", "qu'elles", "qu'un", "qu'une", "qu'est",
    "qu'à", "s'il", "s'ils", "s'est", "s'en", "s'y", "m'a", "m'en", "m'appelle", "t'as", "t'es",
    "t'en", "aujourd'hui", "jusqu'à", "jusqu'au", "jusqu'ici", "quelqu'un", "quelqu'une",
    "lorsqu'il", "puisqu'il", "presqu'île",
    # hyphenated
    "peut-être", "est-ce", "qu'est-ce", "c'est-à-dire", "après-midi", "week-end", "rendez-vous",
    "là-bas", "au-dessus", "au-dessous", "vis-à-vis", "grand-mère", "grand-père",
    "moi-même", "toi-même", "lui-même", "elle-même", "nous-mêmes", "vous-même", "eux-mêmes",
    "celui-ci", "celle-ci", "ceux-ci", "celui-là", "celle-là", "quelques-uns",
    "a-t-il", "a-t-elle", "va-t-il", "dit-il", "est-il", "est-elle", "peut-on",
    "as-tu", "sais-tu", "veux-tu", "peux-tu", "vas-tu", "voulez-vous", "pouvez-vous",
    "savez-vous", "allez-vous", "pensez-vous", "dis-moi", "dites-moi", "excusez-moi",
    "laisse-moi", "écoute-moi", "attends-moi",
    # tech vocabulary missing from wordfreq's top list
    "azerty", "qwerty", "bépo", "apk", "mirabelle",
]


def bare(w: str) -> str:
    """Lowercase, accents and apostrophes/hyphens removed, œ/æ expanded: 'C'était' -> 'cetait'."""
    lower = w.lower().replace("œ", "oe").replace("æ", "ae")
    nfd = unicodedata.normalize("NFD", lower)
    return "".join(c for c in nfd if "a" <= c <= "z")


def drop_unaccented_misspellings(words: dict[str, int], keep: set[str]) -> dict[str, int]:
    """wordfreq keeps common misspellings like 'ecole', 'cest', 'jaime', 'dont' (for don't).
    Drop a plain-letters entry when a spelled-with-accents/apostrophe variant of it is at least
    5x more frequent (scores are zipf*1000, so 700 points). Real pairs such as ou/où, a/à,
    sur/sûr, la/là survive because the plain word is the frequent one or close to it, and the
    words of [keep] always do."""
    best: dict[str, tuple[str, int]] = {}
    for w, score in words.items():
        if bare(w) != w.lower() and (bare(w) not in best or score > best[bare(w)][1]):
            best[bare(w)] = (w, score)
    out = {}
    for w, score in words.items():
        b = bare(w)
        if w not in keep and b == w.lower() and b in best and best[b][1] - score >= 700:
            continue
        out[w] = score
    return out


def drop_rare_misspellings(words: dict[str, int], keep: set[str]) -> dict[str, int]:
    """wordfreq also keeps frequent misspellings ('teh', 'recieve', 'untill', 'realy', 'aprés',
    'déja', 'toujour'). A dictionary word is never corrected on Space,
    so these would block the fix. Drop a rare entry when a much more common word is one cheap
    slip away from it, unless it is in [keep]. Scores are zipf*1000: 2000 points = 100x more common."""
    by_lower = {w.lower(): s for w, s in words.items()}
    accent_groups: dict[str, list[str]] = {}
    for w in words:
        accent_groups.setdefault(bare(w), []).append(w)

    def variants(w: str):
        for i in range(len(w) - 1):  # swapped neighbours
            if w[i] != w[i + 1]:
                yield w[:i] + w[i + 1] + w[i] + w[i + 2:]
        for i in range(len(w)):
            if i + 1 < len(w) and w[i] == w[i + 1]:  # doubled letter typed twice
                yield w[:i] + w[i + 1:]
            if w[i].isalpha():  # doubled letter typed once
                yield w[:i] + w[i] + w[i:]
        yield w + "s"

    out = {}
    dropped = []
    for w, score in words.items():
        if w in keep:
            out[w] = score
            continue
        lw = w.lower()
        slip = score < 3300 and len(lw) >= 3 and any(by_lower.get(v, 0) >= score + 2000 for v in variants(lw))
        # Same word with a missing or wrong accent ("déja" for "déjà", "aprés" for "après"),
        # 30x rarer. Not when this one adds an accent the other lacks ("pressé", "dés").
        accent = score < 4100 and any(
            o != w and words[o] >= score + 1500 and only_accents_differ(w, o) for o in accent_groups.get(bare(w), [])
        )
        if slip or accent:
            dropped.append((w, "slip" if slip else "accent"))
            continue
        out[w] = score
    for kind in ("slip", "accent"):
        some = sorted((w for w, k in dropped if k == kind), key=lambda w: -words[w])
        print(f"  dropped {len(some)} ({kind}), most common: {some[:30]}")
    return out


def only_accents_differ(w: str, o: str) -> bool:
    """Same letters; wherever w has an accent, o has one too (just maybe a different one)."""
    w = unicodedata.normalize("NFC", w).lower()
    o = unicodedata.normalize("NFC", o).lower()
    if len(w) != len(o) or w == o:
        return False
    for a, b in zip(w, o):
        if a == b:
            continue
        if bare(a) != bare(b):
            return False
        if bare(a) == a:  # w plain here, o accented: fine
            continue
        if bare(b) == b:  # w accented, o plain: w is a different word
            return False
    return True


def build_lexicon(lang: str, extras: list[str], out_file: Path) -> None:
    words: dict[str, int] = {}
    for w in top_n_list(lang, SIZES[lang]):
        w = w.replace("’", "'")
        if not VALID.match(w):
            continue
        if len(w) == 1 and w not in SINGLE_OK[lang]:
            continue
        if w in FRAGMENTS[lang] or w in NOT_WORDS[lang]:
            continue
        if lang == "en":
            w = EN_CAPITALIZED.get(w, w)
        freq = int(zipf_frequency(w, lang) * 1000)
        if freq > 0:
            words[w] = max(words.get(w, 0), freq)
    for w in extras:
        if " " in w:
            continue
        score = int(zipf_frequency(w, lang) * 1000)
        words[w] = max(words.get(w, 0), score, 3500)

    words = drop_unaccented_misspellings(words, REAL_WORDS[lang])
    words = drop_rare_misspellings(words, REAL_WORDS[lang])
    missing = sorted(REAL_WORDS[lang] - words.keys())
    if missing:
        raise SystemExit(f"{lang}: real words missing from the dictionary: {', '.join(missing)}")
    sorted_items = sorted(words.items(), key=lambda kv: kv[1], reverse=True)
    with out_file.open("w", encoding="utf-8") as f:
        for w, score in sorted_items:
            f.write(f"{w}\t{score}\n")
    print(f"Wrote {len(sorted_items)} entries to {out_file}")


if __name__ == "__main__":
    build_lexicon("en", EXTRA_EN, RAW_DIR / "en_words.txt")
    build_lexicon("fr", EXTRA_FR, RAW_DIR / "fr_words.txt")
