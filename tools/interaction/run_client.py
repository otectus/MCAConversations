#!/usr/bin/env python3
"""Run the MCA interaction-screen checks in a disposable production client.

Only packaged jars are loaded, from exactly the --mod list given, so a missing runtime dependency or an
optional class that leaked into a common path fails here even when the development environment hides it.

  run_client.py --work /tmp/run1 --install <launcher dir> --loader neoforge-21.1.268 --minecraft 1.21.1 \
      --java <jdk21>/bin/java --xvfb <Xvfb> --mod mca.jar --mod mcaconversations.jar --mod mca-interaction-checks.jar

Success needs PASS.txt, no FAIL.txt, a zero exit code and no crash report.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time
import uuid


def allowed(rules):
    result = not rules
    for rule in rules or []:
        target = rule.get('os', {})
        if target.get('name', 'linux') == 'linux' and target.get('arch', 'amd64') in ('amd64', 'x86_64') \
                and not rule.get('features'):
            result = rule['action'] == 'allow'
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    for name in ('work', 'install', 'xvfb'):
        parser.add_argument('--' + name, type=Path, required=True)
    for name in ('loader', 'minecraft', 'java'):
        parser.add_argument('--' + name, required=True)
    parser.add_argument('--mod', action='append', type=Path, required=True)
    parser.add_argument('--config', action='append', type=Path, default=[], help='file copied into config/')
    parser.add_argument('--styles', default='', help='comma separated dialogue styles; empty runs all of them')
    parser.add_argument('--world', type=Path, help='save made by an earlier run, to open instead of a new world')
    parser.add_argument('--property', action='append', default=[], help='extra -D system property, name=value')
    parser.add_argument('--connect', help='host:port of a server to join instead of opening a world of its own')
    parser.add_argument('--player', default='InteractQa', help='offline player name')
    parser.add_argument('--display', default=':98')
    parser.add_argument('--heap', default='2500M')
    parser.add_argument('--timeout', type=int, default=900)
    args = parser.parse_args()
    work, install = args.work.resolve(), args.install.resolve()
    if work.exists():
        parser.error('refusing to reuse ' + str(work))
    for directory in ('mods', 'natives', 'config'):
        (work / directory).mkdir(parents=True)
    manifest = {}
    for mod in args.mod:
        mod = mod.resolve(strict=True)
        shutil.copy2(mod, work / 'mods' / mod.name)
        manifest[mod.name] = {'source': str(mod), 'sha256': hashlib.sha256(mod.read_bytes()).hexdigest()}
    (work / 'artifacts.json').write_text(json.dumps(manifest, indent=2))
    (work / 'config/mca.json').write_text(json.dumps({
        'version': 1 if args.minecraft == '1.20.1' else 2, 'launchIntoDestiny': False,
        'enableVillagerPlayerModel': False, 'enablePlayerShaders': False}))
    if args.world:
        shutil.copytree(args.world.resolve(strict=True), work / 'saves/interaction-checks')
    for config in args.config:
        shutil.copy2(config.resolve(strict=True), work / 'config' / config.name)
    (work / 'options.txt').write_text('onboardAccessibility:false\npauseOnLostFocus:false\nguiScale:2\n'
                                      'soundCategory_master:0.0\nskipMultiplayerWarning:true\n')
    vanilla = json.loads((install / 'versions' / args.minecraft / (args.minecraft + '.json')).read_text())
    loader = json.loads((install / 'versions' / args.loader / (args.loader + '.json')).read_text())
    libraries = {}
    for library in vanilla['libraries'] + loader['libraries']:
        if allowed(library.get('rules')):
            parts = library['name'].split(':')
            libraries[':'.join(parts[:2]) + (':' + parts[3] if len(parts) > 3 else '')] = library
    classpath = [str((install / 'libraries' / item['downloads']['artifact']['path']).resolve(strict=True))
                 for item in libraries.values() if item.get('downloads', {}).get('artifact')]
    classpath.append(str(install / 'versions' / args.minecraft / (args.minecraft + '.jar')))
    player = args.player
    values = {
        'auth_player_name': player, 'version_name': args.loader, 'game_directory': str(work),
        'assets_root': str(install / 'assets'), 'assets_index_name': vanilla['assetIndex']['id'],
        'auth_uuid': uuid.UUID(bytes=hashlib.md5(('OfflinePlayer:' + player).encode()).digest(), version=3).hex,
        'auth_access_token': '0', 'clientid': '', 'auth_xuid': '', 'user_type': 'legacy',
        'version_type': 'release', 'natives_directory': str(work / 'natives'),
        'launcher_name': 'InteractionChecks', 'launcher_version': '1', 'classpath': ':'.join(classpath),
        'classpath_separator': ':', 'library_directory': str(install / 'libraries'),
    }

    def expand(arguments):
        result = []
        for argument in arguments:
            if isinstance(argument, dict):
                if not allowed(argument.get('rules')):
                    continue
                argument = argument['value']
            for value in argument if isinstance(argument, list) else [argument]:
                value = re.sub(r'\$\{([^}]+)\}', lambda match: values[match[1]], value)
                if value.startswith('-DignoreList='):
                    value += ',' + args.minecraft + '.jar'
                result.append(value)
        return result

    command = [args.java, '-Xmx' + args.heap, '-Dinteraction.output=' + str(work),
               '-Dinteraction.styles=' + args.styles, *('-D' + item for item in args.property),
               *expand(vanilla['arguments']['jvm'] + loader['arguments']['jvm']), loader['mainClass'],
               *expand(vanilla['arguments']['game'] + loader['arguments']['game']), '--width', '1280', '--height', '800']
    if args.connect:
        command[2:2] = ['-Dinteraction.remote=true']
        command += ['--quickPlayMultiplayer', args.connect]
    (work / 'launch-command.json').write_text(json.dumps(command, indent=2))
    environment = dict(os.environ, DISPLAY=args.display, LIBGL_ALWAYS_SOFTWARE='1', LP_NUM_THREADS='3')
    environment.pop('WAYLAND_DISPLAY', None)
    with (work / 'display.log').open('w') as display_log, (work / 'client.log').open('w') as log:
        display = subprocess.Popen([str(args.xvfb.resolve()), args.display, '-screen', '0', '1280x800x24',
                                    '-nolisten', 'tcp', '-ac'], stdout=display_log, stderr=display_log)
        process = None
        code = -1
        try:
            time.sleep(1)
            process = subprocess.Popen(command, cwd=work, env=environment, stdout=log, stderr=subprocess.STDOUT)
            try:
                code = process.wait(timeout=args.timeout)
            except subprocess.TimeoutExpired:
                print('timed out')
        finally:
            if process is not None and process.poll() is None:
                process.terminate()
                try:
                    process.wait(timeout=15)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait()
            display.terminate()
            display.wait(timeout=15)
    reports = sorted((work / 'crash-reports').glob('*.txt')) if (work / 'crash-reports').is_dir() else []
    step = (work / 'STEP.txt').read_text().strip() if (work / 'STEP.txt').is_file() else 'before the scenario'
    if code == 0 and (work / 'PASS.txt').is_file() and not (work / 'FAIL.txt').exists() and not reports:
        print('PASS', work, (work / 'PASS.txt').read_text().splitlines()[0])
        return
    print('FAIL', work, 'exit', code, 'at step:', step)
    if (work / 'FAIL.txt').is_file():
        print('\n'.join((work / 'FAIL.txt').read_text().splitlines()[:30]))
    for report in reports:
        print(report)
        print('\n'.join(report.read_text().splitlines()[:40]))
    sys.exit(1)


if __name__ == '__main__':
    main()
