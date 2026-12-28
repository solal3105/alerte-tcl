"""Tests des Noëls passés ajoutés à l'entraînement : `python3 -m unittest discover -s velov-prevision`."""
from __future__ import annotations

import datetime as dt
import unittest
from unittest import mock

import numpy as np

import christmas
import training
from readings import DAY
from test_training import DAY_SLOTS, synthetic_grid


def at(text: str) -> int:
    return int(dt.datetime.fromisoformat(text).replace(tzinfo=dt.timezone.utc).timestamp())


NOEL_2025 = (at("2025-12-19T23:00"), at("2026-01-04T23:00"))
NOEL_2026 = (at("2026-12-18T23:00"), at("2027-01-03T23:00"))
CALENDAR = {"feries": [], "vacances": [[start * 1000, end * 1000] for start, end in (NOEL_2025, NOEL_2026)]}


class SeasonTest(unittest.TestCase):
    def test_the_christmas_holidays_of_a_winter(self):
        self.assertEqual(NOEL_2026, christmas.holidays_of(2026, CALENDAR))
        self.assertIsNone(christmas.holidays_of(2024, CALENDAR))

    def test_only_a_model_used_or_judged_during_the_holidays_needs_them(self):
        for day, near in (("2026-11-23", False), ("2026-11-30", True), ("2026-12-28", True), ("2027-01-11", True), ("2027-01-18", False), ("2027-06-07", False)):
            self.assertEqual(near, christmas.is_near(at(f"{day}T02:17"), CALENDAR), day)

    def test_out_of_season_the_relay_is_not_asked(self):
        with mock.patch("readings.download") as download:
            self.assertEqual([], christmas.lessons("https://relais.example", at("2026-10-26T02:17"), 56, [], CALENDAR, None, print))
        download.assert_not_called()


class LessonsTest(unittest.TestCase):
    NOW = at("2026-12-28T02:17")

    def lessons(self, download) -> tuple[list[training.Lesson], list[str]]:
        logged = []
        # Dix jours avant les vacances de 2025, puis dix jours dedans.
        grid = synthetic_grid(20, 5)
        grid.start = NOEL_2025[0] - 10 * DAY
        with mock.patch("readings.download", side_effect=download) as self.download, \
                mock.patch("readings.build_grid", side_effect=lambda table: grid if len(table) else None):
            return christmas.lessons("https://relais.example", self.NOW, 7, [], CALENDAR, "cache", logged.append), logged

    def test_a_past_christmas_carries_the_habit_of_the_weeks_before_it(self):
        found, _ = self.lessons(lambda *args: np.zeros((1, 7)))
        self.assertEqual(1, len(found), "un seul Noël passé est au calendrier")
        rows, cols = found[0].rows, found[0].cols
        self.assertGreaterEqual(rows["t0"].min(), NOEL_2025[0])
        self.assertTrue((cols["vacances"] == 1).all())
        grid = synthetic_grid(20, 5)
        grid.start = NOEL_2025[0] - 10 * DAY
        before = training.training_rows(grid, 3 * DAY_SLOTS, 10 * DAY_SLOTS)
        self.assertLess((before["t0"] + before["xq"] * 900).max(), NOEL_2025[0])
        expected = training.lesson(rows, training.habit_of(before, [], CALENDAR), [], CALENDAR)
        np.testing.assert_array_equal(expected.cols["hab_velos"], cols["hab_velos"])

    def test_only_the_days_needed_are_asked_and_kept_apart(self):
        self.lessons(lambda *args: np.zeros((1, 7)))
        _, first_day, _, cache, _, last_day = self.download.call_args.args
        self.assertEqual((dt.date(2025, 12, 12), dt.date(2026, 1, 4), "cache/noels/2025"), (first_day, last_day, cache))

    def test_a_winter_absent_or_unreadable_never_blocks_the_training(self):
        self.assertEqual([], self.lessons(lambda *args: np.zeros((0, 7)))[0])
        found, logged = self.lessons(OSError("relais en panne"))
        self.assertEqual([], found)
        self.assertIn("Noël 2025 illisible", logged[0])


if __name__ == "__main__":
    unittest.main()
