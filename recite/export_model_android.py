"""Makes the recitation model for the Android app: ONNX, Hafs only, weights in half precision (41 MB instead of 83).

  python export_model_android.py model/onnx/model-fp32.onnx OUT.onnx     (pip install onnx numpy)

The Android app downloads this file from audio.mujassir.com. To change it: upload OUT.onnx under a new name, and put
its address, version, SHA-256 and size (printed at the end) in ReciteSource, in
android-native/recite-model/src/main/kotlin/com/mujassir/daura/recitemodel/ReciteModel.kt. The app takes full precision too.

In: mel, float32 [1, 80, frames], an even number of frames up to 3000. Out: logprobs, float32 [1, frames / 2, 43],
natural logarithms.

Only the weights are halved, and turned back once while the model loads. The phone's processor computes in full
precision: nothing is lost in log(softmax), and it needs no half-precision version of every step.
"""
import hashlib
import os
import sys

import numpy as np
import onnx
from onnx import TensorProto, helper, numpy_helper

HAFS = 0
SMALL = 1024  # numbers; smaller weights stay as they are

model = onnx.load(sys.argv[1])
graph = model.graph

# The choice of reading becomes part of the model.
kept = [i for i in graph.input if i.name != 'riwaya']
if len(kept) == len(graph.input):
    sys.exit('This model has no riwaya input: is it the published one?')
del graph.input[:]
graph.input.extend(kept)
graph.initializer.append(numpy_helper.from_array(np.array([HAFS], np.int64), 'riwaya'))

casts = []
for weight in graph.initializer:
    if weight.data_type != TensorProto.FLOAT:
        continue
    full = numpy_helper.to_array(weight)
    if full.size < SMALL:
        continue
    half = full.astype(np.float16)
    if not np.isfinite(half).all():
        sys.exit(f'{weight.name} does not fit in half precision')
    name = weight.name
    weight.CopyFrom(numpy_helper.from_array(half, name + '.half'))
    casts.append(helper.make_node('Cast', [name + '.half'], [name], name=name + '.full', to=TensorProto.FLOAT))
for cast in reversed(casts):
    graph.node.insert(0, cast)

model.producer_name = 'recite/export_model_android.py'
model.doc_string = 'HisnLabs Tajweed v2 (Apache-2.0), Hafs only: names the sounds of a Quran recitation.'
onnx.checker.check_model(model, full_check=True)
onnx.save(model, sys.argv[2])

with open(sys.argv[2], 'rb') as f:
    print('sha256', hashlib.sha256(f.read()).hexdigest())
print('bytes ', os.path.getsize(sys.argv[2]))
