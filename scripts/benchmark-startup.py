"""Compare old Natural reading startup to the short-opening streaming path.
Uses the packaged model and matching sherpa-onnx 1.12.30 CPU bindings.
Host timings are not Android measurements.
"""
import pathlib, tempfile, wave, time, json, shutil
import numpy as np
import sherpa_onnx as s
root=pathlib.Path(__file__).resolve().parents[1]/'app/src/main/assets/voice'
with tempfile.TemporaryDirectory() as tmp:
    decoder=pathlib.Path(tmp)/'decoder.onnx'
    with decoder.open('wb') as f:
        for part in sorted((root/'decoder.int8.onnx.parts').glob('part-*')):
            with part.open('rb') as src: shutil.copyfileobj(src,f)
    z=s.OfflineTtsZipvoiceModelConfig(tokens=str(root/'tokens.txt'),encoder=str(root/'encoder.int8.onnx'),decoder=str(decoder),vocoder=str(root/'vocos_24khz.onnx'),lexicon=str(root/'lexicon.txt'),data_dir=str(root/'espeak-ng-data'))
    t=s.OfflineTts(s.OfflineTtsConfig(model=s.OfflineTtsModelConfig(zipvoice=z,num_threads=4,provider='cpu'),max_num_sentences=1))
    def config(i):
        with wave.open(str(root/'references'/f'{i}.wav'),'rb') as w:
            rate=w.getframerate(); a=np.frombuffer(w.readframes(w.getnframes()),dtype='<i2').astype(np.float32)/32768
        g=s.GenerationConfig(); g.reference_audio=a.tolist(); g.reference_sample_rate=rate
        g.reference_text=(root/'references'/f'{i}.txt').read_text(); g.num_steps=4
        return g
    first='The house had been quiet all afternoon.'
    old=first+' By the time Mara opened the window, the rain had stopped, leaving the street bright with reflected light. Somewhere beyond the garden wall, a bicycle bell rang twice.'
    for name,text,stream in [('old_natural',old,False),('new_natural',first,True)]:
        g=config(1); first_pcm=[]
        if stream:
            g.silence_scale=1.; g.extra={'max_char_in_sentence':'100','min_char_in_sentence':'30'}
        start=time.monotonic()
        def cb(samples, progress):
            if len(samples) and not first_pcm: first_pcm.append(time.monotonic()-start)
            return 1
        result=t.generate(text,g,cb if stream else None)
        elapsed=time.monotonic()-start
        assert len(result.samples)>1000
        print(json.dumps({'case':name,'first_pcm_s':round(first_pcm[0] if first_pcm else elapsed,3),'total_s':round(elapsed,3),'audio_s':round(len(result.samples)/result.sample_rate,3)}),flush=True)
    for i in (1000,1001,1002,1003):
        g=config(i); g.silence_scale=1.; g.extra={'max_char_in_sentence':'100','min_char_in_sentence':'30'}
        result=t.generate('The rain fell softly.',g)
        a=np.asarray(result.samples); assert len(a)>1000 and np.isfinite(a).all() and np.max(np.abs(a))>.01
        print(json.dumps({'voice':i,'audio_s':round(len(a)/result.sample_rate,3)}),flush=True)
