"""Verify the Aroha Android release artifact and native CI reports."""
import os
from pathlib import Path
import re
import sys
from xml.etree import ElementTree
from zipfile import ZipFile


def verify(check):
    build = Path('app/build')
    if check == 'release-bundle':
        bundles = list((build / 'outputs/bundle/productionRelease').glob('*.aab'))
        mapping = build / 'outputs/mapping/productionRelease/mapping.txt'
        if len(bundles) != 1 or not mapping.is_file() or mapping.stat().st_size == 0:
            raise ValueError('Expected one production AAB and its R8 mapping')
        with ZipFile(bundles[0]) as archive:
            names = archive.namelist()
            if 'BundleConfig.pb' not in names or any(
                re.fullmatch(r'META-INF/[^/]+\.(SF|RSA|DSA|EC)', name, re.IGNORECASE) for name in names
            ):
                raise ValueError('Expected an unsigned Android app bundle')
        return len(bundles)
    if check == 'release-lint':
        report = ElementTree.parse(build / 'reports/lint-results-productionRelease.xml').getroot()
        if report.tag != 'issues' or any(issue.get('severity') in ('Fatal', 'Error') for issue in report):
            raise ValueError('Release lint reported errors or an invalid report')
        return 1

    reports = (build / 'test-results/testEmulatorDebugUnitTest').glob('TEST-*.xml')
    cases = [case for report in reports for case in ElementTree.parse(report).iter('testcase')]
    if not cases or any(case.find(state) is not None for case in cases for state in ('failure', 'error', 'skipped')):
        raise ValueError('Expected nonempty JVM tests with every selected test passing')
    return len(cases)


if __name__ == '__main__':
    kind = sys.argv[1]
    if kind not in ('release-bundle', 'release-lint', 'jvm-tests'):
        raise SystemExit('Unknown Android check')
    count = verify(kind)
    print(f"{kind} output verified ({count}) at {os.environ.get('GITHUB_SHA', 'local')}")
