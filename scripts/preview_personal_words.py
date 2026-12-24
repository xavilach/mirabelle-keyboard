"""Print the words the personal dictionary would learn from a usage log (W-16).

    python3 scripts/preview_personal_words.py <usage-log.txt> [--dict DIR]

Replays the log's events with the keyboard's rule: a word is learnt when Space's fix of it is
undone and it is then committed as typed (`undo_accept`), when its "typed" chip is tapped
(`pick` with `keep_typed`), or when it is committed as typed with no fix shown in 3 different
fields (`field_start` opens a field). Only words in neither dictionary count: `DIR` holds
`en_words.txt` and `fr_words.txt` (default: app/src/main/res/raw; run
scripts/generate_dictionaries.py first for the full lists). Logged `learn` events are listed
too. The log stays on your machine: never commit it.
"""

import argparse
import json
import re
import sys
from collections import OrderedDict
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
REPEAT_FIELDS = 3  # TuningConfig.LEARN_REPEAT_FIELDS
PENDING_MAX = 200  # TuningConfig.LEARN_PENDING_MAX
ELISIONS = {"l", "d", "j", "m", "n", "s", "t", "c", "qu", "jusqu", "lorsqu", "puisqu", "quoiqu"}
WORD = re.compile(r"^[^\W\d_](?:[^\W\d_]|['-])*[^\W\d_]$")


def learnable(token: str, elision: bool = True) -> str | None:
    """The word `token` would be learnt as (PersonalWords.learnable), or None."""
    word = token.strip().replace("’", "'")
    if elision:
        head, sep, tail = word.partition("'")
        if sep and head.lower() in ELISIONS:
            word = tail
    if len(word) > 40 or not WORD.match(word):
        return None
    if word[0].isupper() and word[1:] == word[1:].lower():
        word = word.lower()
    return word


def load_words(directory: Path) -> set[str]:
    words: set[str] = set()
    for lang in ("en", "fr"):
        path = directory / f"{lang}_words.txt"
        if not path.exists():
            sys.exit(f"missing {path}")
        for line in path.read_text(encoding="utf-8").splitlines():
            words.add(line.split("\t")[0].strip().lower())
    return words


def preview(lines, dictionary: set[str]) -> list[tuple[str, str]]:
    """(word, via) for each word learnt, in order."""
    learnt: dict[str, str] = {}
    pending: OrderedDict[str, set[int]] = OrderedDict()
    order: list[tuple[str, str]] = []
    field = 0
    reverted: str | None = None
    swiped = False
    elision = False
    last_space = ("", "")  # (typed, word Space would apply) of the last engine event

    def learn(word: str, via: str) -> None:
        learnt[word.lower()] = word
        pending.pop(word.lower(), None)
        order.append((word, via))

    def committed(token: str, via: str) -> None:
        word = learnable(token, elision=elision)
        if word is None or word.lower() in learnt or word.lower() in dictionary:
            return
        if via != "plain":
            learn(word, via)
            return
        fields = pending.pop(word.lower(), set()) | {field}
        if len(fields) >= REPEAT_FIELDS:
            learn(word, "repeat")
            return
        pending[word.lower()] = fields
        while len(pending) > PENDING_MAX:
            pending.popitem(last=False)

    for line in lines:
        try:
            event = json.loads(line)
        except json.JSONDecodeError:
            continue
        if not isinstance(event, dict):
            continue
        kind = event.get("e")
        if kind == "field_start":
            if not event.get("restarting"):
                field += 1
            reverted = None
            swiped = False
            elision = event.get("lang") in ("fr", "both")
        elif kind == "lang":
            elision = event.get("lang") in ("fr", "both")
        elif kind == "swipe":
            swiped = True
        elif kind == "engine":
            last_space = (event.get("typed", ""), event.get("space", ""))
        elif kind == "undo_accept":
            reverted = event.get("typed", "")
        elif kind == "pick":
            if event.get("via") == "keep_typed":
                committed(event.get("chosen", ""), "typed_chip")
            reverted = None
            swiped = False
        elif kind == "commit" and event.get("via") in ("space", "punct", "enter"):
            if not swiped:
                text = event.get("text", "")
                if text == reverted:
                    committed(text, "undo")
                elif last_space == (text, ""):
                    committed(text, "plain")
            reverted = None
            swiped = False
        elif kind == "learn":
            order.append((event.get("word", ""), f"logged {event.get('via', '')}"))
    return order


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("log", type=Path)
    parser.add_argument("--dict", type=Path, default=ROOT / "app" / "src" / "main" / "res" / "raw")
    args = parser.parse_args()
    with args.log.open(encoding="utf-8", errors="replace") as f:
        for word, via in preview(f, load_words(args.dict)):
            print(f"{word}\t{via}")


if __name__ == "__main__":
    main()
