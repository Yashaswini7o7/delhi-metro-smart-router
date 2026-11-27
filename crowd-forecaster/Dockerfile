FROM python:3.12-slim
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY . .
# Use the committed model if it loads with the installed library versions;
# otherwise (missing, or trained with an incompatible scikit-learn) retrain here (~2 min).
RUN python -c "from crowd.predictor import Artifact; Artifact.load('artifacts/model.joblib')" \
    || python -m crowd.train
EXPOSE 8000
# hosting platforms (e.g. Render) pass PORT; default 8000 locally
CMD ["sh", "-c", "uvicorn crowd.service:app --host 0.0.0.0 --port ${PORT:-8000}"]
