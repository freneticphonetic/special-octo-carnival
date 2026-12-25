#!/usr/bin/env python3
"""Build-time provisioning only. A fully provisioned checkout makes no downloads."""
import hashlib, os, pathlib, shutil, tarfile, tempfile, urllib.request
root=pathlib.Path(__file__).resolve().parents[1]
asset=root/'app/src/main/assets/voice'
jni=root/'app/src/main/jniLibs/arm64-v8a'
sources=[
 ('zipvoice.tar.bz2','https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/sherpa-onnx-zipvoice-distill-int8-zh-en-emilia.tar.bz2','77219c8b40f4ee8d73a7f902305ff6c1128ef9b54461c41b4ca6ed890b6c2803'),
 ('vocos.onnx','https://github.com/k2-fsa/sherpa-onnx/releases/download/vocoder-models/vocos_24khz.onnx','bcb3b970e384161c4d634f0bb9e999ff1c471b34c9bc0b1049a5014065ed3cc0'),
 ('sherpa.tar.bz2','https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.12.30/sherpa-onnx-v1.12.30-android.tar.bz2','b5d161284e8f4d43861f1b7e131bbfe99084bca683659242c0eafd164ac0165d'),
]
def digest(p):
    h=hashlib.sha256()
    with p.open('rb') as f:
        for b in iter(lambda:f.read(1048576),b''): h.update(b)
    return h.hexdigest()
def unpack(archive,d):
    with tarfile.open(archive,'r:bz2') as t:
        for m in t.getmembers():
            if m.isfile() or m.isdir():
                path=(d/m.name).resolve()
                if not path.is_relative_to(d.resolve()): raise ValueError('Unsafe path')
                if m.isdir(): path.mkdir(parents=True,exist_ok=True)
                else:
                    path.parent.mkdir(parents=True,exist_ok=True)
                    with t.extractfile(m) as src,path.open('wb') as out: shutil.copyfileobj(src,out)
def valid():
    manifest=root/'docs/ASSET-SHA256SUMS'
    if not manifest.is_file(): return False
    return all((root/p).is_file() and digest(root/p)==h for h,p in (line.split('  ',1) for line in manifest.read_text().splitlines()))
if valid():
    print('All bundled assets verified; no download.'); raise SystemExit(0)
with tempfile.TemporaryDirectory() as td:
    tmp=pathlib.Path(td)
    for n,url,h in sources:
        p=tmp/n
        print('Downloading pinned build asset:',n,flush=True)
        with urllib.request.urlopen(url,timeout=120) as src,p.open('wb') as dst: shutil.copyfileobj(src,dst)
        if digest(p)!=h: raise ValueError('Hash mismatch '+n)
    unpack(tmp/'zipvoice.tar.bz2',tmp/'zipvoice')
    unpack(tmp/'sherpa.tar.bz2',tmp/'sherpa')
    model=next((tmp/'zipvoice').iterdir())
    asset.mkdir(parents=True,exist_ok=True); jni.mkdir(parents=True,exist_ok=True)
    for n in ('encoder.int8.onnx','tokens.txt','lexicon.txt'): shutil.copy2(model/n,asset/n)
    shutil.copytree(model/'espeak-ng-data',asset/'espeak-ng-data',dirs_exist_ok=True)
    parts=asset/'decoder.int8.onnx.parts'; parts.mkdir(exist_ok=True)
    with (model/'decoder.int8.onnx').open('rb') as f:
        for i in range(100):
            b=f.read(64*1024*1024)
            if not b: break
            (parts/f'part-{i:02}').write_bytes(b)
    shutil.copy2(tmp/'vocos.onnx',asset/'vocos_24khz.onnx')
    for n in ('libonnxruntime.so','libsherpa-onnx-jni.so'): shutil.copy2(tmp/'sherpa/jniLibs/arm64-v8a'/n,jni/n)
if not valid(): raise SystemExit('Bundled asset manifest verification failed')
