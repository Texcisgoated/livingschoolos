from pathlib import Path
import wave
from piper.voice import PiperVoice
from piper.config import SynthesisConfig

ROOT = Path(__file__).resolve().parent
VOICES = ROOT / "voices"
SAMPLES = ROOT / "samples"
RESPONSES = ROOT / "responses"
NEGATIVES = ROOT / "negative"
SAMPLES.mkdir(exist_ok=True)
RESPONSES.mkdir(parents=True, exist_ok=True)
NEGATIVES.mkdir(exist_ok=True)

phrases = {
    "en": ["Hey Robot", "Hey", "Hi", "Hello", "Hello Robot"],
    "ar": ["السلام عليكم", "هلا", "مرحبا", "أهلين", "يا روبوت", "هاي"],
}
replies = {
    "en": [
        "Hello! It's good to see you.",
        "Hi there! I'm here with you.",
        "Hey! What would you like to explore today?",
        """Hello, everyone! Let's have a great day.""",
        "Hi! Ready when you are.",
    ],
    "ar": [
        "وعليكم السلام! أهلاً بك.",
        "أهلاً وسهلاً! يسعدني وجودك.",
        "مرحباً! كيف أستطيع مساعدتك؟",
        "هلا! أنا هنا معك.",
        "أهلين! هل نبدأ؟",
    ],
}
unrelated = {
    "en": ["Can you open the camera?", "What time is it?", "Today we will study science.",
           "The door is closed.", "Please show me the answer.", "Good morning, class.",
           "Thank you for your help.", "Let's begin our lesson.", "Where is my notebook?",
           "Turn on the lights."],
    "ar": ["افتح الكاميرا من فضلك", "كم الساعة الآن", "اليوم سوف ندرس العلوم",
           "الباب مغلق", "أرني الإجابة من فضلك", "صباح الخير يا طلاب",
           "شكرا على مساعدتك", "لنبدأ الدرس", "أين دفتري", "شغل الأضواء"],
}

def render(voice, text, path, speed=1.0):
    with wave.open(str(path), "wb") as wav:
        voice.synthesize_wav(text, wav, SynthesisConfig(length_scale=speed))

for language, voice_names in [("en", ["en_US-lessac-medium", "en_US-amy-medium", "en_GB-alan-medium"]),
                              ("ar", ["ar_JO-kareem-medium", "ar_JO-clartts-medium"])]:
    for speaker, voice_name in enumerate(voice_names):
        voice = PiperVoice.load(VOICES / (voice_name + ".onnx"))
        for index, phrase in enumerate(phrases[language]):
            render(voice, phrase, SAMPLES / f"{language}-{index}-{speaker}.wav")
            render(voice, phrase, SAMPLES / f"{language}-{index}-{speaker}-slow.wav", 1.18)
        if speaker == 0:
            for index, reply in enumerate(replies[language]):
                render(voice, reply, RESPONSES / f"{language}-{index}.wav")
        for index, unrelated_text in enumerate(unrelated[language]):
            render(voice, unrelated_text, NEGATIVES / f"{language}-{index}-{speaker}.wav")
        del voice
print("generated", len(list(SAMPLES.glob("*.wav"))), "phrase samples and", len(list(RESPONSES.glob("*.wav"))), "cached replies")
