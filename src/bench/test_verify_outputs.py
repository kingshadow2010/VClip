"""Fast, media-independent checks for the isolated Minecraft trial verifier."""
import unittest

from verify_outputs import cadence, capture_rate


def measure(timestamps, *, end=4000, discard=(), **options):
    stream = {"nb_frames": len(timestamps), "time_base": "1/30000", "start_pts": 0, "duration_ts": end}
    packets = [{"pts": t, "flags": "_D_" if t in discard else "___"} for t in timestamps]
    return cadence(stream, packets, **options)


class CadenceTest(unittest.TestCase):
    def test_trial_rate_comes_from_target_even_when_measured_throughput_is_low(self):
        row = "CAPTURE_WINDOW h264_qsv 29.7 18 0 23.41 0 capture 60 409 14047000000"
        self.assertEqual(60, capture_rate(row))
        self.assertEqual(0, measure(range(0, 4000, 500), fps=capture_rate(row))["held_slots"])
        with self.assertRaisesRegex(ValueError, "Inconsistent"):
            capture_rate(row + "\n" + row.replace("capture 60", "manual 30"))
        self.assertEqual(30, capture_rate("legacy trial"))

    def test_edit_list_and_presentation_reordering(self):
        result = measure([-1000, 0, 3000, 1000, 2000], discard=(-1000,), constant=True)
        self.assertEqual(4, result["count"])
        self.assertEqual(0, result["held_slots"])
        self.assertAlmostEqual(1000/30, result["max_ms"])

    def test_final_picture_is_included(self):
        result = measure([0, 1000])
        self.assertEqual(2, result["held_slots"])
        self.assertEqual(1, result["long_holds"])
        self.assertEqual(100, result["max_ms"])
        self.assertAlmostEqual(1000/30, result["max_start_ms"])

    def test_rare_freeze_is_visible_despite_good_percentile(self):
        result = measure(range(0, 100000, 1000), end=152000)
        self.assertAlmostEqual(1000/30, result["p99_ms"])
        self.assertAlmostEqual(53000/30, result["max_ms"])
        self.assertEqual(52, result["held_slots"])

    def test_reject_damaged_timing(self):
        for pts in ([], [1000], [0, 1000, 1000], [0, 2001], [0, 4000], [0, 5000]):
            with self.subTest(pts=pts), self.assertRaises(ValueError):
                measure(pts)

    def test_movie_delivery_requires_regular_cadence(self):
        with self.assertRaisesRegex(ValueError, "constant-rate"):
            measure([0, 2000, 3000], constant=True)

    def test_first_of_equal_holds_in_presentation_order(self):
        result = measure([2000, -1000, 0], discard=(-1000,))
        self.assertEqual(0, result["max_start_ms"])
        self.assertAlmostEqual(2000/30, result["max_ms"])

    def test_mismatched_packet_count(self):
        with self.assertRaisesRegex(ValueError, "Packet count"):
            cadence({"nb_frames": 3}, [])


if __name__ == "__main__":
    unittest.main()
