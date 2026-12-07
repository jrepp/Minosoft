import unittest
from pathlib import Path
from unittest.mock import patch

import scale_magnified_compare as comparison


class MagnifiedComparisonTest(unittest.TestCase):
    def test_backgrounds_do_not_mask_silhouette_or_color_differences(self):
        def image(background, colored):
            rows = [bytearray(background * 256) for _ in range(256)]
            for x, y, color in colored:
                rows[y][x*4:x*4+4] = bytes(color)
            return 256, 256, 4, rows

        game = image([51, 51, 51, 255], [(1, 2, [255, 0, 0, 255]), (2, 2, [0, 255, 0, 255])])
        native = image([31, 38, 51, 255], [(1, 2, [255, 0, 0, 255]), (2, 2, [0, 0, 255, 255]), (3, 2, [0, 255, 0, 255])])
        with patch.object(comparison.capture, 'pixels', side_effect=[game, native]):
            self.assertEqual(comparison.compare(Path('game'), Path('native')),
                             {'gamePixels': 2, 'nativePixels': 3, 'silhouetteDifferences': 1, 'overlapDifferentRgba': 1})

    def test_rejects_mismatched_channels(self):
        with patch.object(comparison.capture, 'pixels', side_effect=[(256, 256, 3, []), (256, 256, 4, [])]):
            with self.assertRaisesRegex(ValueError, 'dimensions'):
                comparison.compare(Path('game'), Path('native'))


if __name__ == '__main__':
    unittest.main()
