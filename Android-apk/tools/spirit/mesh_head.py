"""Adapt the CC BY 4.0 Sproutling Mascot from Meshy to the garden rig.

The source is the unmodified, untextured Meshy 6 Lite download. See README.md.
All geometry processing runs offline. No model services are used by this script.
"""
from hashlib import sha256
import json
from pathlib import Path
import struct

import numpy as np


SOURCE = Path(__file__).with_name('Meshy-6-Lite.glb')
SOURCE_SHA = '8158605a1e1dc368489fb47a994934d5acd5c7ec9ede18adf674f81b5397775e'
CREDIT = ('Adapted from Sproutling Mascot by Meshy (https://www.meshy.ai), CC BY 4.0 '
          '(https://creativecommons.org/licenses/by/4.0/). Separated, textured, animated '
          'and fitted with new facial features for ReHealth.')


def read_source():
    data = SOURCE.read_bytes()
    if sha256(data).hexdigest() != SOURCE_SHA:
        raise ValueError('Expected the original Meshy 6 Lite download, see README.md')
    size = struct.unpack_from('<I', data, 12)[0]
    doc = json.loads(data[20:20+size])

    def read(i, dtype):
        view = doc['bufferViews'][i]
        offset = 28 + size + view.get('byteOffset', 0)
        return np.frombuffer(data, dtype, view['byteLength']//4, offset).reshape(-1, 3)

    return read(0, '<f4').astype(float), read(1, '<u4').astype(int)


def align(points):
    # Undo tilt from the reference pose so the head can move about its own pivot.
    roll, yaw = np.radians([8.94, -6.2])
    c, s = np.cos(roll), np.sin(roll)
    u, v = np.cos(yaw), np.sin(yaw)
    axes = np.array([[u*c, -s, v*c], [u*s, c, v*s], [-v, 0, u]])
    return (points - [-.005, .186, -.008]) @ axes * 1.235


def normals(points, faces):
    a, b, c = points[faces].transpose(1, 0, 2)
    cross = np.cross(b-a, c-a)
    result = np.zeros_like(points)
    for i in range(3):
        np.add.at(result, faces[:, i], cross)
    return result / np.linalg.norm(result, axis=1, keepdims=True)


def skin_uv(points, tile):
    # Share left/right pigment, fading into a solid mint strip before the ears.
    # This also avoids UV discontinuities along the back and between the buds.
    x, y, z = points.T
    t = np.clip((.33-z)/.29, 0, 1)
    pigment = np.abs(x) + (1.18-np.abs(x))*t*t*(3-2*t)
    u = pigment/1.24
    v = (.96-y)/1.56
    left, top, width, height = tile
    return (np.stack([u, v], axis=-1).clip(0, 1) * [width-8, height-8] + [left+4, top+4])/1024


def indexed(vertices, faces):
    ids, remap = np.unique(faces.ravel(), return_inverse=True)
    return vertices[ids], remap.reshape(-1, 3)


def seal(vertices, faces):
    # Join each open loop to its centre. The cap on the scalp sits below the
    # leaf geometry, so swapping it for a crown won't expose the hollow head.
    edges = np.vstack([faces[:, [0, 1]], faces[:, [1, 2]], faces[:, [2, 0]]])
    _, ids, counts = np.unique(np.sort(edges, axis=1), return_index=True, return_counts=True, axis=0)
    boundary = edges[ids[counts == 1]]
    for upper in (False, True):
        rim = boundary[(vertices[boundary[:, 0], 1] > 0) == upper]
        center = vertices[rim[:, 0]].mean(axis=0)
        center[1] = .455 if upper else -.572
        center[3:6] = [0, 1 if upper else -1, 0]
        fan = np.column_stack((rim[:, 1], rim[:, 0], np.full(len(rim), len(vertices))))
        vertices = np.vstack([vertices, center])
        faces = np.vstack([faces, fan])
    return vertices, faces


class Head:
    def __init__(self, tile, original_body=False):
        raw, faces = read_source()
        xyz = align(raw)
        # Compute smooth normals before splitting the mesh to avoid a lighting seam.
        vertices = np.hstack([xyz, normals(xyz, faces), skin_uv(xyz, tile)])
        centroid_y = xyz[faces, 1].mean(axis=1)
        lower = faces[(centroid_y >= -.522) & (centroid_y <= .507)]
        if original_body:
            # Match the colour at the UV seam to the top of the painted body.
            vertices[:, 7] += .024*np.clip((-.46-xyz[:, 1])/.05, 0, 1)
            vertices[:, 7] = vertices[:, 7].clip(4/1024, 508/1024)
            self.head = indexed(vertices, faces[centroid_y >= -.522])
            self.body = indexed(np.hstack([raw, vertices[:, 3:6]]), faces[centroid_y < -.522])
        else:
            self.leaves = indexed(vertices, faces[centroid_y > .507])
            self.head = seal(*indexed(vertices, lower))
        patch = xyz[lower]
        self.front = patch[patch[:, :, 2].max(axis=1) > .32]

    def depth(self, x, y):
        return depth(self.front, x, y)


def depth(triangles, x, y):
    # Intersect each probe with the original triangles along the face axis.
    # Taking the nearest surface keeps the smile and lids on the curved cheeks.
    a, b, c = triangles.transpose(1, 0, 2)
    e, f = b-a, c-a
    det = e[:, 0]*f[:, 1] - e[:, 1]*f[:, 0]
    depths = []
    for start in range(0, x.size, 64):
        dx = x.ravel()[start:start+64, None] - a[:, 0]
        dy = y.ravel()[start:start+64, None] - a[:, 1]
        with np.errstate(divide='ignore', invalid='ignore'):
            u = (dx*f[:, 1] - dy*f[:, 0])/det
            v = (dy*e[:, 0] - dx*e[:, 1])/det
            z = a[:, 2] + u*e[:, 2] + v*f[:, 2]
        inside = (u >= -1e-8) & (v >= -1e-8) & (u+v <= 1+1e-8)
        depths.append(np.where(inside, z, -np.inf).max(axis=1))
    result = np.concatenate(depths).reshape(x.shape)
    if not np.isfinite(result).all():
        raise ValueError('A projected detail extends beyond the Meshy surface')
    return result
