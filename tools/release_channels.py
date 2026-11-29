"""Geprüfte Android-Pakete zwischen öffentlichen Updatekanälen weiterreichen.

Die Freigabe baut keine APK. Unveränderliche Versions-Releases behalten die
Originaldatei; Kanal-Releases enthalten nur den austauschbaren Metadatenzeiger.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile

REPOSITORY = 'omueller369/RailSoftware'
APK_NAME = 'LokZeitleiste-TF-Portal.apk'
CHANNELS = ('test', 'prerelease', 'stable')


def gh(*arguments, optional=False):
    result = subprocess.run(['gh', *arguments, '--repo', REPOSITORY] if arguments[0] != 'api'
                            else ['gh', *arguments], capture_output=True, text=True)
    if result.returncode:
        if optional and '404' in result.stderr:
            return None
        raise RuntimeError(result.stderr.strip())
    return result.stdout


def release(tag, optional=False):
    raw = gh('api', f'repos/{REPOSITORY}/releases/tags/{tag}', optional=optional)
    return json.loads(raw) if raw else None


def download(tag, directory):
    gh('release', 'download', tag, '--dir', str(directory), '--pattern', APK_NAME, '--pattern', 'update.json')
    return json.loads((directory/'update.json').read_text())


def validate(metadata, apk):
    assert metadata['application_id'] == 'de.lokzeitleiste.app', 'Falsches Android-Paket'
    assert isinstance(metadata['version_code'], int) and 100000 < metadata['version_code'] < 2100000000
    assert re.fullmatch(r'\d+\.\d+\.\d+\.\d+', metadata['version_name'])
    assert re.fullmatch('[a-f0-9]{40}', metadata['source_commit'])
    assert re.fullmatch(r'android-test-[1-9]\d*', metadata['source_tag'])
    assert metadata['version_code'] == 100000 + int(metadata['source_tag'].rsplit('-', 1)[1])
    assert metadata['sha256'] == hashlib.sha256(apk.read_bytes()).hexdigest(), 'APK-Prüfsumme stimmt nicht'
    expected = f'https://github.com/{REPOSITORY}/releases/download/{metadata["release_tag"]}/{APK_NAME}'
    assert metadata['apk_url'] == expected, 'APK muss aus dem unveränderlichen Versions-Release stammen'
    assert isinstance(metadata['build_run_id'], int) and metadata['build_run_id'] > 0
    assert all(isinstance(metadata['notes'].get(lang), str) and metadata['notes'][lang] for lang in ('de','pl','en'))
    assert metadata['channel'] in CHANNELS


def promotion(metadata, target, tag, confirmation):
    assert confirmation == 'FREIGEBEN', 'Freigabebestätigung fehlt'
    assert target in ('prerelease', 'stable')
    assert metadata['channel'] == ('test' if target == 'prerelease' else 'prerelease'), 'Kanalstufen dürfen nicht übersprungen werden'
    version = '.'.join(metadata['version_name'].split('.')[:3])
    pattern = re.escape('v'+version) + (r'-rc\.[1-9]\d*' if target == 'prerelease' else '')
    assert re.fullmatch(pattern, tag), 'Release-Tag passt nicht zu Version oder Kanal'
    result = dict(metadata, channel=target, release_tag=tag)
    result['apk_url'] = f'https://github.com/{REPOSITORY}/releases/download/{tag}/{APK_NAME}'
    return result


def history_entry(metadata):
    return {key: metadata[key] for key in ('version_name', 'version_code', 'source_tag', 'release_tag', 'notes')}


def channel_pointer(metadata, previous=None):
    if previous:
        assert previous['channel'] == metadata['channel']
        assert metadata['version_code'] >= previous['version_code'], 'Kanal darf nicht zurückgesetzt werden'
        if metadata['version_code'] == previous['version_code']:
            assert metadata['sha256'] == previous['sha256'], 'Dieselbe Version darf keine andere APK erhalten'
    history = [history_entry(metadata)]
    history += [entry for entry in (previous or {}).get('history', []) if entry['version_code'] != metadata['version_code']]
    return dict(metadata, history=history[:50])


def previous_pointer(channel, directory):
    tag = 'updates-'+channel
    existing = release(tag, optional=True)
    if not existing:
        return None
    cache = directory/'previous';cache.mkdir(exist_ok=True)
    gh('release', 'download', tag, '--dir', str(cache), '--pattern', 'update.json', '--clobber')
    return json.loads((cache/'update.json').read_text())


def publish_pointer(metadata, directory):
    tag = 'updates-'+metadata['channel']
    previous = previous_pointer(metadata['channel'], directory)
    existing = previous is not None
    pointer = channel_pointer(metadata, previous)
    path = directory/'pointer';path.mkdir()
    (path/'update.json').write_text(json.dumps(pointer, ensure_ascii=False, indent=2)+'\n')
    if existing:
        gh('release', 'upload', tag, str(path/'update.json'), '--clobber')
    else:
        args = ['release', 'create', tag, str(path/'update.json'), '--target', metadata['source_commit'],
                '--title', 'Rail Software · '+metadata['channel'], '--notes', 'Updatekanal. Geprüfte APK und Versionsstand siehe update.json.', '--latest=false']
        if metadata['channel'] != 'stable':
            args.append('--prerelease')
        gh(*args)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('action', choices=('publish-test', 'promote'))
    parser.add_argument('--source-tag', required=True)
    parser.add_argument('--dry-run', action='store_true')
    parser.add_argument('--channel', choices=('prerelease', 'stable'))
    parser.add_argument('--release-tag')
    parser.add_argument('--confirmation')
    args = parser.parse_args()
    assert re.fullmatch(r'(android-test-[1-9]\d*|v\d+\.\d+\.\d+-rc\.[1-9]\d*)', args.source_tag)
    with tempfile.TemporaryDirectory() as temporary:
        directory = Path(temporary)
        source = release(args.source_tag)
        assert not source['draft']
        package = directory/'package';package.mkdir()
        metadata = download(args.source_tag, package)
        assert metadata['release_tag'] == args.source_tag
        validate(metadata, package/APK_NAME)
        if args.action == 'publish-test':
            assert metadata['channel'] == 'test'
            if os.environ.get('GITHUB_SHA'):
                assert metadata['source_commit'] == os.environ['GITHUB_SHA']
                assert metadata['build_run_id'] == int(os.environ['GITHUB_RUN_ID'])
        else:
            # Nur erfolgreich abgeschlossene Builds dürfen zur Abnahme weitergereicht werden.
            run = json.loads(gh('api', f'repos/{REPOSITORY}/actions/runs/{int(metadata["build_run_id"])}'))
            assert run['conclusion'] == 'success' and run['head_sha'] == metadata['source_commit']
            assert run['path'] == '.github/workflows/android.yml' and run['event'] in ('push', 'workflow_dispatch')
            metadata = promotion(metadata, args.channel, args.release_tag, args.confirmation)
            # Vor einem öffentlichen Release prüfen, ob auch der Kanal vorwärts geht.
            channel_pointer(metadata, previous_pointer(args.channel, directory))
            original = directory/'original';original.mkdir()
            gh('release', 'download', metadata['source_tag'], '--dir', str(original), '--pattern', 'update.json')
            built = json.loads((original/'update.json').read_text())
            for key in ('application_id','version_name','version_code','sha256','source_commit','build_run_id','source_tag'):
                assert metadata[key] == built[key], 'Freigabe weicht vom Original-Build ab'
            existing = release(args.release_tag, optional=True)
            if existing:
                resumed = directory/'resumed';resumed.mkdir()
                gh('release', 'download', args.release_tag, '--dir', str(resumed), '--pattern', 'update.json')
                assert json.loads((resumed/'update.json').read_text()) == metadata, 'Versions-Releases werden niemals überschrieben'
            if args.dry_run:
                print(f'Freigabe geprüft, nichts veröffentlicht: {args.source_tag} → {args.release_tag} ({args.channel})')
                return
            (package/'update.json').write_text(json.dumps(metadata, ensure_ascii=False, indent=2)+'\n')
            validate(metadata, package/APK_NAME)
            notes = package/'notes.md'
            notes.write_text(f'Freigabe aus {args.source_tag}. Original-Build: {metadata["source_commit"]}.\n\n'+metadata['notes']['de']+'\n\nAPK unverändert; SHA-256: '+metadata['sha256']+'\n')
            command = ['release', 'create', args.release_tag, str(package/APK_NAME), str(package/'update.json'), '--target', metadata['source_commit'],
                       '--title', 'Rail Software '+metadata['version_name'], '--notes-file', str(notes), '--latest='+('true' if args.channel=='stable' else 'false')]
            if args.channel == 'prerelease':
                command.append('--prerelease')
            if not existing:
                gh(*command)
        publish_pointer(metadata, directory)
        print(f'Kanal {metadata["channel"]}: {metadata["version_name"]} / {metadata["release_tag"]}')


if __name__ == '__main__':
    main()
