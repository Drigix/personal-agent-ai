#!/bin/sh
# Starts the Ollama server and pulls the models from MODEL / EMBEDDING_MODEL.
# The container becomes "healthy" only once both models are available (see healthcheck).
set -e

echo "Starting ollama server..."
ollama serve &
SERVER_PID=$!

echo "Waiting for ollama server to be ready..."
until ollama list > /dev/null 2>&1; do
  sleep 2
done

for m in "${MODEL}" "${EMBEDDING_MODEL}"; do
  [ -z "$m" ] && continue
  echo "Pulling model: $m"
  ollama pull "$m"
done

echo "Models ready."
wait "$SERVER_PID"
