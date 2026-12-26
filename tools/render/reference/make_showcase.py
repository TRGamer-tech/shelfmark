#!/usr/bin/env python3
"""The library in showcase-pages.json: a reader with a whole year behind them, for the pictures of the pages.

    python3 tools/render/reference/make_showcase.py

The books, days and numbers are those of the approved pictures (pages/), so that both can be laid beside each other.
The clock of the pictures stands at 26 December 2026, 14:49. Titles and authors are real, the reader is not.
"""

import json
from datetime import date
from pathlib import Path

HERE = Path(__file__).resolve().parent
EPOCH = date(1970, 1, 1)
s = 11


def chance():
    global s
    s = s * 16807 % 2147483647
    return s / 2147483647


def day(text):
    return (date.fromisoformat(text) - EPOCH).days


def at(d, hour=19, minute=30):
    return (d * 24 + hour) * 3_600_000 + minute * 60_000


books, sessions = [], []


def book(title, authors, pages, status, **more):
    n = len(books) + 1
    b = {"id": n, "title": title, "authors": authors, "pageCount": pages, "format": "HARDCOVER" if n % 3 else "PAPERBACK", "status": status, "addedAt": at(day("2025-01-02")) + n * 86_400_000, "updatedAt": at(day("2026-12-20")) + n * 1000, **more}
    books.append(b)
    return b


def session(b, d, start, end, minutes=None, **more):
    sessions.append({"id": len(sessions) + 1, "bookId": b["id"], "startedAt": at(d, 18 + len(sessions) % 4), "startPage": start, "endPage": end, "minutes": float(minutes or round((end - start) * (0.92 + 0.2 * chance()))), **more})


taken = set()


def read(title, authors, pages, finished, **more):
    """A book that was finished on this day, read in evenings before it."""
    end = day(finished)
    b = book(title, authors, pages, "READ", finishedOn=end, currentPage=pages, readCount=1, **more)
    parts = max(2, round(pages / 46))
    days, d = [end], end
    while len(days) < parts:
        d -= 1 if chance() < 0.55 else 2
        days.append(d)
    b["startedOn"] = days[-1]
    page = 0
    for i, d in enumerate(reversed(days)):
        to = pages if i == parts - 1 else round(pages * (i + 0.75 + 0.5 * chance()) / parts)
        session(b, d, page, max(page + 5, to) if to < pages else pages)
        page = max(page + 5, to) if to < pages else pages
    return b


# What is being read, on the days of the approved calendar.
vorleser = book("Der Vorleser", "Bernhard Schlink", 206, "READING", currentPage=68, startedOn=day("2026-12-01"), genres="Roman", format="HARDCOVER")
dune = book(
    "Dune", "Frank Herbert", 896, "READING", currentPage=301, startedOn=day("2026-12-05"), faceOut=True, favorite=True, rating=4.0, spice=2, format="HARDCOVER", publisher="Heyne", publishedYear="1965",
    language="de", isbn="9783453317178", genres="Science-Fiction, Klassiker", tags="Wüste", series="Der Wüstenplanet", seriesPosition=1.0,
    review="Wüste, Politik, Würmer. Nochmal lesen, aber diesmal mit der Karte daneben. Und mit mehr Wasser.",
    description="Auf dem Wüstenplaneten Arrakis wird das Kostbarste gewonnen, was es im Universum gibt. Als die Familie Atreides ihn übernimmt, ahnt nur einer, was das kosten wird.",
)
middlemarch = book("Middlemarch", "George Eliot", 904, "READING", currentPage=301, startedOn=day("2026-12-05"), genres="Klassiker", format="HARDCOVER")

# The year that hangs in the case, month by month.
for title, authors, pages, finished, more in [
    ("Emma", "Jane Austen", 474, "2026-01-11", {"rating": 4.5, "genres": "Klassiker"}),
    ("Krabat", "Otfried Preussler", 256, "2026-01-24", {"rating": 5.0, "genres": "Fantasy", "favorite": True}),
    ("Momo", "Michael Ende", 304, "2026-02-15", {"rating": 5.0, "genres": "Fantasy", "favorite": True}),
    ("Solaris", "Stanislaw Lem", 238, "2026-03-04", {"rating": 3.5, "genres": "Science-Fiction"}),
    ("Effi Briest", "Theodor Fontane", 350, "2026-03-16", {"rating": 3.0, "genres": "Klassiker"}),
    ("Der Steppenwolf", "Hermann Hesse", 278, "2026-03-28", {"rating": 4.0, "genres": "Klassiker"}),
    ("Babel", "R. F. Kuang", 560, "2026-04-19", {"rating": 4.5, "spice": 1, "genres": "Fantasy"}),
    ("Tintenherz", "Cornelia Funke", 576, "2026-05-09", {"rating": 4.0, "genres": "Fantasy"}),
    ("Frankenstein", "Mary Shelley", 280, "2026-05-23", {"rating": 4.5, "genres": "Klassiker"}),
    ("Die Wand", "Marlen Haushofer", 285, "2026-06-06", {"rating": 5.0, "genres": "Roman", "favorite": True}),
    ("Medea", "Christa Wolf", 236, "2026-06-14", {"rating": 3.5, "genres": "Roman"}),
    ("Tschick", "Wolfgang Herrndorf", 256, "2026-06-27", {"rating": 4.5, "genres": "Roman"}),
    ("Ulysses", "James Joyce", 987, "2026-07-29", {"rating": 2.5, "genres": "Klassiker", "review": "Geschafft. Fragt nicht."}),
    ("Moby-Dick", "Herman Melville", 720, "2026-08-13", {"rating": 4.0, "genres": "Klassiker"}),
    ("Darkmouth", "Shane Hegarty", 400, "2026-08-19", {"rating": 3.0, "genres": "Fantasy"}),
    ("Walden", "Henry David Thoreau", 352, "2026-08-25", {"rating": 3.5, "genres": "Klassiker"}),
    ("Faust", "Johann Wolfgang von Goethe", 160, "2026-08-31", {"rating": 4.0, "genres": "Klassiker"}),
    ("Der Prozess", "Franz Kafka", 288, "2026-09-12", {"rating": 4.5, "genres": "Klassiker"}),
    ("Persuasion", "Jane Austen", 272, "2026-09-26", {"rating": 5.0, "genres": "Klassiker", "favorite": True, "review": "Der Brief. Mehr sage ich nicht."}),
    ("The Hobbit", "J. R. R. Tolkien", 310, "2026-10-17", {"rating": 5.0, "genres": "Fantasy", "favorite": True}),
    ("Jane Eyre", "Charlotte Brontë", 624, "2026-11-14", {"rating": 5.0, "genres": "Klassiker"}),
    ("Carmilla", "Sheridan Le Fanu", 144, "2026-11-22", {"rating": 4.0, "spice": 2, "genres": "Klassiker"}),
]:
    read(title, authors, pages, finished, **more)
kafka = book("Die Verwandlung", "Franz Kafka", 80, "READ", finishedOn=day("2026-12-15"), startedOn=day("2026-12-15"), currentPage=80, readCount=1, rating=4.0, genres="Klassiker", review="Montag halt.")

# The year before.
for title, authors, pages, finished, more in [
    ("Wuthering Heights", "Emily Brontë", 416, "2025-02-09", {"rating": 4.0}),
    ("Heidi", "Johanna Spyri", 240, "2025-03-01", {"rating": 4.5}),
    ("Dracula", "Bram Stoker", 488, "2025-04-12", {"rating": 4.0}),
    ("Siddhartha", "Hermann Hesse", 136, "2025-05-04", {"rating": 3.5}),
    ("Homo faber", "Max Frisch", 203, "2025-05-25", {"rating": 4.0}),
    ("Pride and Prejudice", "Jane Austen", 432, "2025-07-19", {"rating": 5.0}),
    ("Der Besuch der alten Dame", "Friedrich Dürrenmatt", 155, "2025-08-30", {"rating": 4.5}),
    ("The Name of the Wind", "Patrick Rothfuss", 662, "2025-10-18", {"rating": 4.5}),
    ("Das Parfum", "Patrick Süskind", 320, "2025-11-22", {"rating": 4.0}),
]:
    read(title, authors, pages, finished, genres="Klassiker" if pages % 2 else "Roman", **more)

for title, authors, pages in [("Der Richter und sein Henker", "Friedrich Dürrenmatt", 118), ("Der Zauberberg", "Thomas Mann", 1008), ("Die unendliche Geschichte", "Michael Ende", 480), ("Sense and Sensibility", "Jane Austen", 409), ("Schachnovelle", "Stefan Zweig", 110), ("The Left Hand of Darkness", "Ursula K. Le Guin", 304), ("Stiller", "Max Frisch", 448), ("Northanger Abbey", "Jane Austen", 256)]:
    book(title, authors, pages, "NONE")
for title, authors, pages in [("King of Greed", "Ana Huang", 400), ("The Dispossessed", "Ursula K. Le Guin", 387), ("Mansfield Park", "Jane Austen", 507), ("Piranesi", "Susanna Clarke", 272)]:
    book(title, authors, pages, "WISHLIST", ownership="NOT_OWNED")
book("Finnegans Wake", "James Joyce", 628, "ABANDONED", currentPage=17, startedOn=day("2026-08-01"), rating=1.0)

# December, day by day.
log = {1: (vorleser, 22), 2: (vorleser, 24), 3: (vorleser, 22), 5: (middlemarch, 38), 6: (middlemarch, 42), 8: (middlemarch, 36), 9: (middlemarch, 30), 11: (dune, 62), 12: (dune, 58), 13: (dune, 60), 15: (kafka, 80), 17: (dune, 41), 19: (dune, 43), 20: (dune, 37), 22: (middlemarch, 31), 23: (middlemarch, 29), 24: (middlemarch, 34), 25: (middlemarch, 36), 26: (middlemarch, 25)}
at_page = {}
for d, (b, pages) in log.items():
    start = at_page.get(b["id"], 0)
    session(b, day(f"2026-12-{d:02d}"), start, start + pages)
    at_page[b["id"]] = start + pages
assert at_page == {vorleser["id"]: 68, middlemarch["id"]: 301, dune["id"]: 301, kafka["id"]: 80}, at_page

ids = {b["title"]: b["id"] for b in books}
lists = {
    "Fantasy": ["Krabat", "Momo", "Babel", "Tintenherz", "The Hobbit"],
    "Ferienlektüre": ["Persuasion", "Tschick", "The Name of the Wind"],
    "Lieblinge": ["Dune", "Krabat", "Momo", "Die Wand", "Persuasion", "The Hobbit", "Jane Eyre"],
    "Geschenkt": ["Tintenherz", "Piranesi"],
    "Klassiker": ["Emma", "Effi Briest", "Faust", "Moby-Dick", "Der Prozess", "Jane Eyre"],
    "Nochmals": ["Dune", "Solaris", "Der Steppenwolf", "Homo faber"],
}
shelves = [{"id": 100 + i, "name": name, "position": i, "createdAt": at(day("2025-01-01"))} for i, name in enumerate(lists)]
links = [{"bookId": ids[t], "shelfId": 100 + i, "faceOut": t in ("Dune", "Persuasion") and name == "Lieblinge"} for i, (name, titles) in enumerate(lists.items()) for t in titles]

# Their ids give them the colours of the approved picture: yellow, pink, green, orange.
quotes = [
    {"id": 4, "bookId": ids["Der Prozess"], "text": "Jemand musste Josef K. verleumdet haben, denn ohne dass er etwas Böses getan hätte, wurde er eines Morgens verhaftet.", "page": 7, "note": "Bester erster Satz überhaupt!"},
    {"id": 1, "bookId": ids["Wuthering Heights"], "text": "He’s more myself than I am. Whatever our souls are made of, his and mine are the same.", "page": 82, "note": "Gänsehaut."},
    {"id": 2, "bookId": ids["Moby-Dick"], "text": "It is not down in any map; true places never are.", "page": 61},
    {"id": 3, "bookId": ids["Die Verwandlung"], "text": "Als Gregor Samsa eines Morgens aus unruhigen Träumen erwachte, fand er sich in seinem Bett zu einem ungeheueren Ungeziefer verwandelt.", "page": 5, "note": "Montag halt."},
]
for i, q in enumerate(quotes):
    q["createdAt"] = at(day("2026-12-20") - i)

vault = {
    "exportedAt": at(day("2026-12-26"), 13, 0),
    "books": books, "shelves": shelves, "links": links, "quotes": quotes, "sessions": sorted(sessions, key=lambda x: x["startedAt"]),
    "notes": [
        {"id": 1, "bookId": dune["id"], "title": "Wer ist wer", "text": "Leto Vater, Jessica Mutter, Paul Sohn. Harkonnen: die anderen.", "page": 34, "createdAt": at(day("2026-12-11"))},
        {"id": 2, "bookId": dune["id"], "text": "Karte vorne im Buch benutzen!", "createdAt": at(day("2026-12-12"))},
    ],
    "goals": [{"id": 1, "target": 24, "startDay": day("2026-01-01"), "endDay": day("2026-12-31"), "repeat": "YEARLY", "createdAt": at(day("2026-01-01"))}],
    "purchases": [{"id": 1, "bookId": dune["id"], "day": day("2026-11-28"), "price": 24.9, "currency": "CHF", "store": "Orell Füssli"}],
    "ornaments": json.loads((HERE / "showcase-vault.json").read_text())["ornaments"],
    "prefs": {"profileName": "Ivy", "theme": "ember", "viewMode": "SPINES", "sort": "ADDED", "motion": True, "faceOutReading": False, "festive": False, "wallpaper": ""},
}
(HERE / "showcase-pages.json").write_text(json.dumps(vault, ensure_ascii=False, indent=1) + "\n")
year = [b for b in books if b.get("finishedOn", 0) >= day("2026-01-01")]
done = [x for x in sessions if x["startedAt"] >= at(day("2026-01-01"), 0, 0)]
print(len(books), "books,", len(year), "finished in 2026,", sum(x["endPage"] - x["startPage"] for x in done), "pages,", round(sum(x["minutes"] for x in done) / 60), "h,", len({x["startedAt"] // 86_400_000 for x in done}), "reading days,", len(sessions), "sessions")
