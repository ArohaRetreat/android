import unittest

from scripts.device_smoke import SUITES, passed


class DeviceResults(unittest.TestCase):
    def test_success(self):
        for suite, message in SUITES.items():
            output = f'INSTRUMENTATION_RESULT: stream={message}\r\nINSTRUMENTATION_CODE: -1\r\n'
            self.assertTrue(passed(suite, output))
            self.assertFalse(passed(suite, output.replace('-1', '0')))
            self.assertFalse(passed(suite, output.replace(message, 'wrong suite')))

    def test_missing_crashed_or_incomplete(self):
        for output in ('', 'INSTRUMENTATION_CODE: -1', 'INSTRUMENTATION_FAILED',
                       'INSTRUMENTATION_RESULT: stream=All 23 routes: x\nINSTRUMENTATION_CODE: -1',
                       'INSTRUMENTATION_RESULT: stream=Process crashed.\nINSTRUMENTATION_CODE: 0'):
            self.assertFalse(passed('routes', output))
