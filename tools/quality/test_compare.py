import unittest
from compare import compare, describe, MATCH


def run(**values):
    return dict(dict.fromkeys(MATCH, "test"), revision="fixture", version="1", measurements=values)


class ComparisonTest(unittest.TestCase):
    def test_tail_and_threshold(self):
        before = run(latency_ms=[100]*20)
        result = compare(before, run(latency_ms=[105]*18+[111]*2))["changes"]["latency_ms"]
        self.assertEqual(5, result["median"]["percent"])
        self.assertEqual(11, result["p95"]["percent"])
        self.assertTrue(result["investigate"])
        self.assertFalse(compare(before, run(latency_ms=[105]*20))["changes"]["latency_ms"]["investigate"])

    def test_bad_singletons_survive_percentiles(self):
        for kind in ("incorrect_total", "content_loss", "functional", "integrity", "privacy"):
            good = int(kind in ("functional", "integrity", "privacy"))
            old = run(**{kind: [good]*100})
            new = run(**{kind: [good]*99+[1-good]})
            self.assertTrue(compare(old, new)["changes"][kind]["investigate"])

    def test_incomplete_or_unmatched_runs_are_never_passes(self):
        a = run(cer=[.1])
        self.assertEqual("BLOCKED", compare(a, dict(a, device="other"))["changes"]["cer"]["status"])
        self.assertEqual("NOT TESTED", compare(a, run(iou=[1]))["changes"]["cer"]["status"])
        for bad in ([float("nan")], [], [-1]):
            with self.assertRaises(ValueError):
                describe(bad)

    def test_zero_and_reverse_direction(self):
        result = compare(run(cer=[0], iou=[1]), run(cer=[.01], iou=[.99]))["changes"]
        self.assertIsNone(result["cer"]["median"]["percent"])
        self.assertTrue(all(v["investigate"] for v in result.values()))
