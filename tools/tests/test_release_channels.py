"""Freigaben dürfen weder Kanalstufen überspringen noch die geprüfte APK austauschen."""
import hashlib
import json
from unittest.mock import patch
import importlib.util
from pathlib import Path
import tempfile
import unittest

spec=importlib.util.spec_from_file_location('release_channels',Path(__file__).resolve().parents[1]/'release_channels.py')
release=importlib.util.module_from_spec(spec);spec.loader.exec_module(release)


class ReleaseChannelsTest(unittest.TestCase):
    def setUp(self):
        self.directory=tempfile.TemporaryDirectory();self.addCleanup(self.directory.cleanup)
        self.apk=Path(self.directory.name)/'package.apk';self.apk.write_bytes(b'unchanged signed package fixture')
        self.metadata={'application_id':'de.lokzeitleiste.app','version_name':'0.28.33.40','version_code':100102,
                       'sha256':hashlib.sha256(self.apk.read_bytes()).hexdigest(),'source_tag':'android-test-102',
                       'source_commit':'a'*40,'release_tag':'android-test-102','channel':'test','build_run_id':123,
                       'apk_url':'https://github.com/omueller369/RailSoftware/releases/download/android-test-102/LokZeitleiste-TF-Portal.apk',
                       'notes':{'de':'Hinweis','pl':'Informacja','en':'Note'}}

    def test_same_apk_and_build_identity_survive_both_promotions(self):
        candidate=release.promotion(self.metadata,'prerelease','v0.28.33-rc.1','FREIGEBEN')
        stable=release.promotion(candidate,'stable','v0.28.33','FREIGEBEN')
        for result in (self.metadata,candidate,stable):
            release.validate(result,self.apk)
            for key in ('sha256','version_name','version_code','source_tag','source_commit','build_run_id'):
                self.assertEqual(result[key],self.metadata[key])
        self.assertEqual(stable['channel'],'stable')

    def test_refuses_skip_missing_approval_and_incorrect_version_tags(self):
        for channel,tag,confirmation in [('stable','v0.28.33','FREIGEBEN'),('prerelease','v0.28.33-rc.1',''),
                                         ('prerelease','v0.28.34-rc.1','FREIGEBEN'),('prerelease','v0.28.33','FREIGEBEN')]:
            with self.subTest(channel=channel,tag=tag),self.assertRaises(AssertionError):
                release.promotion(self.metadata,channel,tag,confirmation)

    def test_refuses_changed_apk_or_package_identity(self):
        for key,value in [('sha256','0'*64),('application_id','other.app'),('version_code',100101),
                          ('apk_url','https://example.com/package.apk'),('channel','unknown')]:
            altered=dict(self.metadata,**{key:value})
            with self.subTest(key=key),self.assertRaises(AssertionError):release.validate(altered,self.apk)

    def test_pointer_prevents_rollback_and_conflicting_same_version(self):
        previous=release.channel_pointer(self.metadata)
        self.assertEqual(release.channel_pointer(self.metadata,previous),previous)
        for changed in (dict(self.metadata,version_code=100101),dict(self.metadata,sha256='0'*64),dict(self.metadata,channel='stable')):
            with self.assertRaises(AssertionError):release.channel_pointer(changed,previous)
        newer=dict(self.metadata,version_code=100103,version_name='0.28.34.41')
        pointer=release.channel_pointer(newer,previous)
        self.assertEqual([item['version_code'] for item in pointer['history']],[100103,100102])


    def test_manual_transport_checks_original_build_before_writing(self):
        candidate=release.promotion(self.metadata,'prerelease','v0.28.33-rc.1','FREIGEBEN')
        writes=[]
        def api(*arguments, optional=False):
            if arguments[0]=='api':
                if '/actions/runs/' in arguments[1]:
                    return json.dumps({'conclusion':'success','head_sha':'a'*40,'path':'.github/workflows/android.yml','event':'push'})
                if arguments[1].endswith('/v0.28.33-rc.1'):
                    return json.dumps({'draft':False})
                return None
            if arguments[:2]==('release','download'):
                directory=Path(arguments[arguments.index('--dir')+1])
                metadata=candidate if arguments[2]=='v0.28.33-rc.1' else self.metadata
                (directory/'update.json').write_text(json.dumps(metadata))
                if release.APK_NAME in arguments:(directory/release.APK_NAME).write_bytes(self.apk.read_bytes())
                return ''
            writes.append(arguments)
            return ''
        arguments=['release_channels.py','promote','--source-tag','v0.28.33-rc.1','--channel','stable',
                   '--release-tag','v0.28.33','--confirmation','FREIGEBEN']
        with patch.object(release,'gh',side_effect=api),patch('sys.argv',arguments+['--dry-run']):
            release.main()
        self.assertEqual(writes,[])
        with patch.object(release,'gh',side_effect=api),patch('sys.argv',arguments):
            release.main()
        created=[args for args in writes if args[:2]==('release','create')]
        self.assertEqual([args[2] for args in created],['v0.28.33','updates-stable'])
        self.assertIn('--latest=true',created[0])
        self.assertNotIn('--prerelease',created[0])

if __name__=='__main__':unittest.main()
