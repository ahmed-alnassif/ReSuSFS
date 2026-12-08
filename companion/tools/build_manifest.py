#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Record reproducible build inputs; never read or publish the signing key."""
import hashlib
import json
from pathlib import Path
import platform
import shutil
import subprocess
import sys

BASE=Path(__file__).resolve().parents[1]
REPOSITORY=BASE.parent

def digest(path):
    result=hashlib.sha256()
    with Path(path).open('rb') as source:
        for block in iter(lambda:source.read(1024*1024),b''):result.update(block)
    return result.hexdigest()

def tool(name,arguments):
    executable=Path(shutil.which(name)).resolve()
    answer=subprocess.run([str(executable),*arguments],stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,check=False)
    if answer.returncode!=0 and not (name=='zipalign' and answer.returncode==2):raise RuntimeError('Cannot identify build tool: '+name)
    return {'sha256':digest(executable),'version':answer.stdout.strip()}

def manifest(android_jar,d8_jar,apk):
    files=[BASE/'AndroidManifest.xml',BASE/'build.sh']
    for directory in [BASE/'src',BASE/'res',BASE/'backend',BASE/'locales',BASE/'tools',REPOSITORY/'webui/public/locales']:
        files.extend(path for path in directory.rglob('*') if path.is_file() and path.suffix in ['.java','.xml','.sh','.py','.json'])
    inputs={str(path.relative_to(REPOSITORY)):digest(path) for path in sorted(files)}
    tools={name:tool(name,arguments) for name,arguments in [('java',['-version']),('javac',['-version']),('aapt2',['version']),('zipalign',['-h']),('apksigner',['version']),('zip',['-v']),('python3',['--version'])]}
    tools['android.jar']={'sha256':digest(android_jar)};tools['d8.jar']={'sha256':digest(d8_jar)}
    signature=subprocess.check_output(['apksigner','verify','--print-certs',str(apk)],text=True)
    certificates=[line.split(': ',1)[1] for line in signature.splitlines() if 'certificate SHA-256 digest:' in line]
    return {'format':1,'host':{'system':platform.system(),'machine':platform.machine()},'parameters':{'java_release':8,'min_api':26,'dex_zip_timestamp':'1980-01-01T00:00:00'},'inputs':inputs,'tools':tools,'apk':{'name':apk.name,'sha256':digest(apk),'signing_certificate_sha256':certificates}}

if __name__=='__main__':
    android_jar,d8_jar,apk=map(Path,sys.argv[1:4])
    result=manifest(android_jar,d8_jar,apk)
    (apk.parent/'build-manifest.json').write_text(json.dumps(result,sort_keys=True,indent=2)+'\n')
