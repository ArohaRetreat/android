import unittest
from scripts.check_skill_updates import missing


class SkillUpdates(unittest.TestCase):
    android = {'skills/service-android/SKILL.md', 'skills/service-android/continuation.md'}
    tooling = {'skills/service-foundation-tooling/SKILL.md',
               'skills/service-foundation-tooling/continuation.md'}

    def test_android(self):
        for path in ('app/src/Main.java', 'gradlew', 'gradle/wrapper/x', 'scripts/install-local.sh'):
            self.assertEqual(set(missing({path})), self.android)
            self.assertFalse(missing({path} | self.android))

    def test_mixed(self):
        files = {'app/build.gradle', '.github/workflows/build.yml'}
        self.assertEqual(set(missing(files | self.android)), self.tooling)
        self.assertFalse(missing(files | self.android | self.tooling))

    def test_docs_and_tooling(self):
        for path in ('README.md', 'scripts/check.sh', 'tests/test.py', 'skills/catalog.json'):
            self.assertEqual(set(missing({path})), self.tooling)

    def test_incomplete(self):
        self.assertEqual(missing({'app/a', 'skills/service-android/SKILL.md'}),
                         ['skills/service-android/continuation.md'])
