"""Original CPU adapter using published ONNX tensor interfaces, not the community runner."""
import json
from pathlib import Path
from types import SimpleNamespace

def load(folder,threads):
    import numpy as np
    import onnxruntime as ort
    import torch
    from torch import nn
    from omnivoice import OmniVoice
    from omnivoice.models.omnivoice import OmniVoiceConfig
    from omnivoice.utils.duration import RuleDurationEstimator
    from transformers import AutoTokenizer
    folder=Path(folder)
    opts=ort.SessionOptions();opts.intra_op_num_threads=threads;opts.inter_op_num_threads=1
    opts.execution_mode=ort.ExecutionMode.ORT_SEQUENTIAL
    def session(name):
        runtime=ort.InferenceSession(str(folder/name),sess_options=opts,providers=['CPUExecutionProvider'])
        if runtime.get_providers()!=['CPUExecutionProvider']:raise RuntimeError('Non-CPU provider selected')
        return runtime
    backbone=session('backbone.int8.onnx');decoder=session('vocoder.fp32.onnx')
    metadata=json.loads((folder/'preprocessor_config.json').read_text())
    class Placeholder(nn.Module):
        def __init__(self):super().__init__();self.config=SimpleNamespace(_attn_implementation='sdpa')
    class Codec:
        device=torch.device('cpu')
        def __init__(self):
            self.config=SimpleNamespace(hop_length=metadata['hop_length'],frame_rate=metadata['sampling_rate']//metadata['hop_length']);self.encoder=None
        def encode(self,wav):
            if self.encoder is None:self.encoder=session('encoder.fp32.onnx')
            values=self.encoder.run(None,{'wav':wav.detach().cpu().numpy().astype(np.float32)})[0]
            return SimpleNamespace(audio_codes=torch.as_tensor(values))
        def decode(self,codes):
            values=decoder.run(None,{'audio_codes':codes.detach().cpu().numpy().astype(np.int64)})[0]
            return SimpleNamespace(audio_values=torch.as_tensor(values))
    model=OmniVoice(OmniVoiceConfig.from_pretrained(folder),llm=Placeholder()).eval()
    model.text_tokenizer=AutoTokenizer.from_pretrained(folder,local_files_only=True,trust_remote_code=False)
    model.sampling_rate=int(metadata['sampling_rate']);model.duration_estimator=RuleDurationEstimator();model.audio_tokenizer=Codec()
    def inference(input_ids=None,audio_mask=None,attention_mask=None,**unused):
        arrays={'input_ids':input_ids.detach().cpu().numpy().astype(np.int64),'audio_mask':audio_mask.detach().cpu().numpy().astype(np.bool_),'attention_mask':attention_mask.detach().cpu().numpy().astype(np.bool_)}
        return SimpleNamespace(logits=torch.as_tensor(backbone.run(None,arrays)[0]))
    model.forward=inference
    return model
