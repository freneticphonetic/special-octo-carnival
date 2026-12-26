"""Offline host smoke for the exact model files shipped with the Android app."""
import pathlib, tempfile, wave, time, json
import numpy as np
import sherpa_onnx as s
root=pathlib.Path(__file__).resolve().parents[1]/'app/src/main/assets/voice'
with tempfile.TemporaryDirectory() as tmp:
    decoder=pathlib.Path(tmp)/'decoder.onnx'
    with decoder.open('wb') as f:
        for part in sorted((root/'decoder.int8.onnx.parts').glob('part-*')):
            with part.open('rb') as src:
                import shutil; shutil.copyfileobj(src,f)
    z=s.OfflineTtsZipvoiceModelConfig(tokens=str(root/'tokens.txt'),encoder=str(root/'encoder.int8.onnx'),decoder=str(decoder),vocoder=str(root/'vocos_24khz.onnx'),lexicon=str(root/'lexicon.txt'),data_dir=str(root/'espeak-ng-data'))
    c=s.OfflineTtsConfig(model=s.OfflineTtsModelConfig(zipvoice=z,num_threads=4,provider='cpu'),max_num_sentences=1)
    assert c.validate()
    t=s.OfflineTts(c)
    for i in (0, 1, 1000, 1001, 1002, 1003):
        with wave.open(str(root/'references'/f'{i}.wav'),'rb') as w:
            rate=w.getframerate(); a=np.frombuffer(w.readframes(w.getnframes()),dtype='<i2').astype(np.float32)/32768
        g=s.GenerationConfig();g.reference_audio=a.tolist();g.reference_sample_rate=rate;g.reference_text=(root/'references'/f'{i}.txt').read_text();g.num_steps=4
        for text in ["The rain came softly across the garden.", "She turned the page and continued reading."]:
            start=time.monotonic()
            result=t.generate(text,g)
            samples=np.asarray(result.samples)
            assert samples.size>1000 and np.isfinite(samples).all() and np.max(np.abs(samples))>.01
            print(json.dumps(dict(voice=i,seconds=round(len(samples)/result.sample_rate,2),rtf=round((time.monotonic()-start)/(len(samples)/result.sample_rate),2),text=text)),flush=True)
