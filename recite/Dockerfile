# The recitation checker, built from this folder: fly deploy recite
FROM python:3.12-slim
WORKDIR /app

# HisnLabs Tajweed v2 (Apache-2.0), pinned to the version the results in README.md were measured with.
ARG MODEL=https://huggingface.co/HisnLabs/tajweed-v2/resolve/b3b0503d32b4d9a8a0447880b4564fd3e9d69c15
ADD --chmod=755 --checksum=sha256:b6914b40296226eb7cb9e906958bbe332981e86797821775d3f813dd0730911e ${MODEL}/imam.py model/
ADD --chmod=755 --checksum=sha256:f1351c5753a77061eb1788b0e4e8863a6e197f0a56ace0adffd2cae6db43f369 ${MODEL}/config.json model/
ADD --chmod=755 --checksum=sha256:44851c4df6bccc718ea56f843693b343539f268a2b340c80abad26cbee8f684d ${MODEL}/onnx/model-fp32.onnx model/onnx/

COPY requirements.txt ./
RUN pip install --no-cache-dir -r requirements.txt
COPY checker.py follower.py qaida.py qaida-teacher.json server.py ./
# Compiled now, so waking up from a full stop is quicker.
RUN python -m compileall -q .

USER nobody
ENV HOST=0.0.0.0 PORT=8080 PYTHONUNBUFFERED=1
EXPOSE 8080
CMD ["python", "server.py"]
