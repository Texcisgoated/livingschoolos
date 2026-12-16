import base64, json, os, sys, wave, array
import numpy as np
from faster_whisper import WhisperModel

model = WhisperModel(
    os.environ.get('FASTER_WHISPER_MODEL', 'Systran/faster-whisper-tiny'),
    device='cpu', compute_type='int8',
    cpu_threads=int(os.environ.get('WHISPER_THREADS', '2')), num_workers=1,
)

for line in sys.stdin:
    try:
        request = json.loads(line)
        raw = base64.b64decode(request['audio'])
        import io
        with wave.open(io.BytesIO(raw), 'rb') as wav:
            samples = array.array('h', wav.readframes(wav.getnframes()))
            rate = wav.getframerate()
        pcm = np.asarray(samples, dtype=np.float32) / 32768.0
        segments, info = model.transcribe(pcm, language=None, task='transcribe', vad_filter=False, beam_size=int(os.environ.get('FASTER_WHISPER_BEAM_SIZE', '5')), temperature=0)
        text = ''.join(segment.text for segment in segments).strip()
        result = {'id': request['id'], 'text': text, 'language': info.language, 'confidence': round(float(info.language_probability), 3)}
    except Exception as exc:
        result = {'id': request.get('id'), 'error': str(exc)}
    sys.stdout.write(json.dumps(result, ensure_ascii=False) + '\n')
    sys.stdout.flush()
