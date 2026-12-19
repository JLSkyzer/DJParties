FROM python:3.12-slim
# yt-dlp seul : le relais ne fait que telecharger ; la conversion (ffmpeg) reste sur le serveur Minecraft.
# [default] = yt-dlp-ejs (resolution des defis de YouTube) ; deno = le moteur JavaScript qu'il utilise.
RUN pip install --no-cache-dir "yt-dlp[default]" deno
WORKDIR /app
COPY relais.py .
RUN useradd -m relais
USER relais
ENV DJ_RELAY_PORT=8099
HEALTHCHECK --interval=60s --timeout=5s CMD python -c "import urllib.request as u; u.urlopen('http://127.0.0.1:8099/api/sante', timeout=3)"
CMD ["python", "-u", "relais.py"]
