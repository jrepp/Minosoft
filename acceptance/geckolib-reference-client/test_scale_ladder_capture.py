import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch

import scale_ladder_capture as scale


class ScaleLadderCaptureTest(unittest.TestCase):
    def test_reference_depth_controls_use_reference_vertices(self):
        root = Path('/native')
        self.assertEqual(scale.depth_control_path(root,'float-lequal','view.png'),root/'scale-depth-float-lequal-view.png')
        self.assertEqual(scale.depth_control_path(root,'reference-float-lequal','view.png'),root/'upstream-scale-depth-float-lequal-view.png')
        self.assertEqual(scale.depth_control_path(root,'viewport','view.png'),root/'scale-full-viewport-view.png')
        self.assertEqual(scale.depth_control_path(root,'reference-viewport','view.png'),root/'upstream-scale-full-viewport-view.png')
        self.assertNotIn('viewport',scale.depth_control_labels({}))
        self.assertIn('reference-viewport',scale.depth_control_labels({'scaleViewportControl':{}}))

    def test_depth_marker_requires_one_valid_state(self):
        log = 'GECKO_SCALE_DEPTH func=515 bits=32 type=5126 viewport=0,0,1708,960'
        self.assertEqual(scale.validate_depth(log),{'function':515,'bits':32,'componentType':5126,'viewport':[0,0,1708,960]})
        for bad in ('',log+'\n'+log,log.replace('func=515','func=0'),log.replace('bits=32','bits=0')):
            with self.assertRaises(ValueError): scale.validate_depth(bad)

    def test_camera_marker_binds_to_fitted_bounds(self):
        expected = scale.camera_for_bounds({'view':[-1.,-2.,-3.,1.,2.,3.]})
        log = f"GECKO_SCALE_CAMERA centerX=0.0 centerY=0.0 scale={expected['scale']} guiScale=2.0"
        scale.validate_camera(log,expected)
        for bad in ('',log+'\n'+log,log.replace('centerX=0.0','centerX=1.0'),log.replace('guiScale=2.0','guiScale=nan')):
            with self.assertRaises(ValueError): scale.validate_camera(bad,expected)

    def test_frame_markers_require_matching_clips_times_and_repeats(self):
        info = {'yaw-0.png':{'clip':None,'seconds':0.,'yawRadians':0.},
                'clip-1-sample-2.png':{'clip':'animation.fixture.scale_zero_x','seconds':.5,'yawRadians':0.}}
        lines = ['GECKO_SCALE_FRAME name=yaw-0.png clip=none tick=0.0 yaw=0',
                 'GECKO_SCALE_FRAME name=yaw-0-repeat.png clip=none tick=0.0 yaw=0',
                 'GECKO_SCALE_FRAME name=clip-1-sample-2.png clip=animation.fixture.scale_zero_x tick=11.0 yaw=0',
                 'GECKO_SCALE_FRAME name=clip-1-sample-2-repeat.png clip=animation.fixture.scale_zero_x tick=11.0 yaw=0']
        self.assertEqual(scale.validate_frame_markers('\n'.join(lines),info),4)
        for broken in ('\n'.join(lines[:-1]), '\n'.join(lines+[lines[0]]),
                       '\n'.join(lines).replace('tick=11.0','tick=12.0',1),
                       '\n'.join(lines).replace('tick=11.0','tick=nan',1)):
            with self.assertRaises(ValueError): scale.validate_frame_markers(broken,info)

    def test_bone_markers_require_expected_interpolated_scales(self):
        info = {'clip-1-sample-2.png':{'clip':'test','seconds':.5,'yawRadians':0.}}
        animations = {'test':{'bones':{'root':{'scale':{'0':[1,1,1],'1':[-1,1,1]}}}}}
        lines = [f'GECKO_SCALE_BONE name={name} bone={bone} x={x} y=1.0 z=1.0'
                 for name in ('clip-1-sample-2.png','clip-1-sample-2-repeat.png')
                 for bone,x in (('root','0.0'),('arm','1.0'))]
        self.assertEqual(scale.validate_bone_markers('\n'.join(lines),info,animations),4)
        with self.assertRaisesRegex(ValueError,'scale differs'):
            scale.validate_bone_markers('\n'.join(lines).replace('x=0.0','x=0.1',1),info,animations)
        with self.assertRaisesRegex(ValueError,'inventory differs'):
            scale.validate_bone_markers('\n'.join(lines[:-1]),info,animations)

    def test_empty_and_disjoint_views_are_unassessed(self):
        pixels = lambda count: (2,1,4,[bytes([0,0,0,255]+([1,1,1,255] if count else [0,0,0,255]))])
        with patch.object(scale.capture,'compare_renderers',side_effect=ValueError('renderers have no overlapping foreground')):
            with patch.object(scale.capture,'pixels',side_effect=[pixels(0),pixels(0)]):
                comparison,reason = scale.compare_samples(Path('a'),Path('b'))
                self.assertIsNone(comparison); self.assertIn('both images',reason['reason'])
            with patch.object(scale.capture,'pixels',side_effect=[pixels(1),pixels(0)]):
                comparison,reason = scale.compare_samples(Path('a'),Path('b'))
                self.assertIsNone(comparison); self.assertEqual(reason['gameForegroundPixels'],1)


if __name__ == '__main__': unittest.main()
