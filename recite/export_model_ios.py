"""Turns the recitation model into one the iPhone runs by itself (Core ML, half precision: 41 MB).

  python export_model_ios.py model/onnx/model-fp32.onnx OUT.mlpackage     (on a Mac: pip install coremltools onnx)

The app holds the compiled model (xcrun coremlcompiler compile OUT.mlpackage FOLDER) without weights/weight.bin, which
it downloads: see ios/Daura/ReciteModel.swift.

The model is a Whisper-base encoder with one layer on top that names the sound of every 20 ms. Only the Hafs
reading is kept, as that is the only one the app checks.
"""
import sys

import coremltools as ct
import numpy as np
import onnx
from coremltools.converters.mil import Builder as mb
from coremltools.converters.mil.mil import types
from onnx import numpy_helper

LAYERS, WIDTH, HEADS = 6, 512, 8

graph = onnx.load(sys.argv[1]).graph
W = {t.name: numpy_helper.to_array(t).astype(np.float32) for t in graph.initializer}
# The exporter renamed the weights of the plain layers; find each by the node that uses it.
for node in graph.node:
    if node.op_type == 'MatMul' and node.input[1] in W:
        W[node.name.strip('/').replace('/MatMul', '')] = W[node.input[1]]

frames = ct.RangeDim(lower_bound=80, upper_bound=3000, default=1280, symbol='frames')


@mb.program(input_specs=[mb.TensorSpec(shape=(1, 80, frames.symbol), dtype=types.fp32)], opset_version=ct.target.iOS18)
def encoder(mel):
    def dense(x, name, bias):
        y = mb.linear(x=x, weight=W[name].T, bias=W[bias] if bias else None)
        return y

    def norm(x, name):
        return mb.layer_norm(x=x, axes=[-1], gamma=W[f'{name}.weight'], beta=W[f'{name}.bias'], epsilon=1e-5)

    def conv(x, name, stride):
        x = mb.conv(x=x, weight=W[f'm.enc.{name}.weight'], bias=W[f'm.enc.{name}.bias'], strides=[stride],
                    pad_type='custom', pad=[1, 1])
        return mb.gelu(x=x, mode='EXACT')

    x = mb.transpose(x=conv(conv(mel, 'conv1', 1), 'conv2', 2), perm=[0, 2, 1])
    count = mb.slice_by_index(x=mb.shape(x=x), begin=[1], end=[2])
    places = mb.slice_by_size(x=W['m.enc.embed_positions.weight'] + W['m.riwaya.weight'][0], begin=[0, 0],
                              size=mb.concat(values=[count, [WIDTH]], axis=0))
    x = mb.add(x=x, y=mb.expand_dims(x=places, axes=[0]))
    for n in range(LAYERS):
        full, short = f'm.enc.layers.{n}', f'layers.{n}'
        y = norm(x, f'{full}.self_attn_layer_norm')

        def heads(name, bias):
            z = dense(y, f'{short}/self_attn/{name}', f'{full}.self_attn.{name}.bias' if bias else None)
            return mb.transpose(x=mb.reshape(x=z, shape=[1, -1, HEADS, WIDTH // HEADS]), perm=[0, 2, 1, 3])

        y = mb.scaled_dot_product_attention(query=heads('q_proj', True), key=heads('k_proj', False), value=heads('v_proj', True))
        y = mb.reshape(x=mb.transpose(x=y, perm=[0, 2, 1, 3]), shape=[1, -1, WIDTH])
        x = mb.add(x=x, y=dense(y, f'{short}/self_attn/out_proj', f'{full}.self_attn.out_proj.bias'))
        y = mb.gelu(x=dense(norm(x, f'{full}.final_layer_norm'), f'{short}/fc1', f'{full}.fc1.bias'), mode='EXACT')
        x = mb.add(x=x, y=dense(y, f'{short}/fc2', f'{full}.fc2.bias'))
    x = dense(norm(x, 'm.enc.layer_norm'), 'phonemes', 'm.heads.phonemes.bias')
    # Not softmax then log: at half precision an unlikely sound would become log(0).
    return mb.sub(x=x, y=mb.reduce_log_sum_exp(x=x, axes=[-1], keep_dims=True), name='logprobs')


model = ct.convert(encoder, inputs=[ct.TensorType('mel', shape=(1, 80, frames))], convert_to='mlprogram',
                   minimum_deployment_target=ct.target.iOS18, compute_precision=ct.precision.FLOAT16)
model.author = 'HisnLabs'
model.license = 'Apache-2.0'
model.short_description = 'HisnLabs Tajweed v2 (Hafs): names the sounds of a Quran recitation.'
model.save(sys.argv[2])
