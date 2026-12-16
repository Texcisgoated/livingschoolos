#!/usr/bin/env bash
# Run from the staged LivingSchoolOS source folder on Ubuntu. No Windows inference.
set -euo pipefail
project="$HOME/living-school-ai"
python3 -m venv "$project/.venv-commentator"
"$project/.venv-commentator/bin/python" -m pip install --upgrade pip
"$project/.venv-commentator/bin/python" -m pip install --index-url https://download.pytorch.org/whl/cpu torch==2.8.0 torchaudio==2.8.0
"$project/.venv-commentator/bin/python" -m pip install omnivoice==0.2.1 soundfile numpy psutil huggingface_hub onnxruntime==1.27.0
mkdir -p "$project/backend/voices" "$project/performance"
cp backend/commentator_worker.py backend/benchmark_commentator.py backend/fetch_commentator_assets.py "$project/backend/"
cp backend/voices/the-commentator.json "$project/backend/voices/"
"$project/.venv-commentator/bin/python" "$project/backend/fetch_commentator_assets.py" --include-int8
"$project/.venv-commentator/bin/python" -m pip freeze > "$project/performance/commentator-environment.txt"
# Benchmark runs are intentionally separate from deployment: results must decide the default engine.
# No existing service, configuration, token, or release is replaced here.
printf '%s\n' 'CPU environment and model assets prepared. Benchmark both engines before selecting the default.'
