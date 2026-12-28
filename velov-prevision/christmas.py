"""
Noëls passés, ajoutés à l'entraînement à l'approche des fêtes.

Les huit semaines d'avant Noël ne ressemblent pas à Noël : les trajets du quotidien s'arrêtent, et un modèle
qui n'a pas vu de fêtes continue de les annoncer. Le relais garde donc les hivers passés, et le robot
apprend des vacances de Noël de chacun. Chaque relevé y porte l'habitude des huit semaines qui précédaient ce
Noël-là, comme l'application la lira cette année.
"""
from __future__ import annotations

import datetime as dt
import os

import readings
import training
from reader import STEP
from readings import DAY

# Hivers passés demandés au relais, qui n'en garde pas davantage (KEPT_WINTERS dans worker.js).
MAX_WINTERS = 4
# Un modèle publié s'affiche au plus 21 jours, et il est jugé sur les sept jours qui précèdent sa publication.
USED_DAYS = 21
JUDGED_DAYS = 7


def seconds(day: dt.date) -> int:
    return int(dt.datetime.combine(day, dt.time(), dt.timezone.utc).timestamp())


def holidays_of(year: int, calendrier: dict) -> tuple[int, int] | None:
    """Vacances de Noël de l'hiver commencé en `year` (début, fin exclue ; secondes epoch), None si le calendrier les ignore."""
    christmas = seconds(dt.date(year, 12, 25)) * 1000
    return next(((start // 1000, end // 1000) for start, end in calendrier["vacances"] if start <= christmas < end), None)


def winter_of(now: int) -> int:
    """Année où commence l'hiver le plus proche : le dernier jusqu'en juin, le prochain ensuite."""
    day = dt.datetime.fromtimestamp(now, dt.timezone.utc)
    return day.year if day.month >= 7 else day.year - 1


def is_near(now: int, calendrier: dict) -> bool:
    """Vrai si le modèle préparé maintenant doit servir, ou être jugé, pendant les vacances de Noël."""
    period = holidays_of(winter_of(now), calendrier)
    return period is not None and now + USED_DAYS * DAY > period[0] and now - (JUDGED_DAYS + 1) * DAY < period[1]


def rows_of(grid: readings.Grid, period: tuple[int, int], habit_days: int, stations: list[dict], calendrier: dict) -> training.Lesson | None:
    """Relevés des vacances `period`, avec l'habitude des `habit_days` jours d'avant ; None s'il en manque un des deux."""
    begin, end = ((instant - grid.start) // STEP for instant in period)
    if begin <= 0:
        return None
    before = training.training_rows(grid, max(0, begin - habit_days * DAY // STEP), begin)
    during = training.training_rows(grid, begin, min(end, len(grid.valid)))
    if not len(before["xq"]) or not len(during["xq"]):
        return None
    return training.lesson(during, training.habit_of(before, stations, calendrier), stations, calendrier)


def lessons(relay: str, now: int, habit_days: int, stations: list[dict], calendrier: dict, cache: str | None, log) -> list[training.Lesson]:
    """Les Noëls passés que garde le relais, hors saison aucun. Un hiver absent ou illisible est sauté :
    le contrôle dira si le modèle se passe de lui."""
    if not is_near(now, calendrier):
        return []
    found = []
    for year in range(winter_of(now) - MAX_WINTERS, winter_of(now)):
        period = holidays_of(year, calendrier)
        if period is None:
            continue
        first_day, last_day = (dt.datetime.fromtimestamp(t, dt.timezone.utc).date() for t in (period[0] - habit_days * DAY, period[1]))
        try:
            table = readings.download(relay, first_day, now, os.path.join(cache, "noels", str(year)) if cache else None, log, last_day)
            grid = readings.build_grid(table)
            lesson = rows_of(grid, period, habit_days, stations, calendrier) if grid else None
        except Exception as exc:
            log(f"::warning::Noël {year} illisible, laissé de côté ({exc})")
            continue
        if lesson:
            log(f"Noël {year} : {len(lesson.rows['xq'])} lignes ajoutées à l'entraînement")
            found.append(lesson)
    return found
