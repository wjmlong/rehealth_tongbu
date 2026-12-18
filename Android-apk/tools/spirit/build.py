"""Build the small rigged-by-parts Xiaoheling asset. Run with Python 3 and NumPy.

Y up, face toward +Z. Pivots and node names are shared with the Android renderer.
No input artwork, external textures, Blender installation or network access required.
"""
import json
import math
from pathlib import Path
import struct
import zlib

import numpy as np

OUT = Path(__file__).resolve().parents[2] / 'app/src/main/res/raw/xiaohelin.glb'
PI = math.pi
# Pixel rectangles on the base colour atlas. Four texel gutters avoid bilinear bleed.
TILES = {
    'head': (0, 0, 1024, 512), 'eye': (0, 512, 512, 512),
    'smile': (512, 512, 256, 192), 'bud': (768, 512, 128, 192),
    'ear': (896, 512, 128, 192), 'torso': (512, 704, 256, 256),
    'arm': (768, 704, 128, 256), 'foot': (896, 704, 128, 256),
    'collar': (512, 960, 128, 64), 'ring': (640, 960, 128, 64),
    'brow': (768, 960, 128, 64),
}


def colour(rgb):
    return np.array(list(bytes.fromhex(rgb)), dtype=float)


def blend(a, b, weight):
    return a + (b - a) * np.asarray(weight)[..., None]


def smooth(a, b, value):
    t = np.clip((value - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def head_radius(y):
    # Wider at the cheeks, with a soft flat chin and a rounded forehead.
    power = .92 + .23 * np.tanh(3.6 * y)
    return np.maximum(0, 1 - y * y) ** (power * .5) * (1 - .045 * y)


def head_depth(x, y):
    return .565 * np.sqrt(np.maximum(0, head_radius(y / .567) ** 2 - (x / .659) ** 2))


def paint(tile, u, v):
    # Coordinates within each tile run from -1 to +1, with +v at the top.
    if tile == 'head':
        y = np.sin(v * PI / 2)
        x = np.abs(head_radius(y) * np.sin(PI * u))
        front = smooth(-.12, .28, np.cos(PI * u))
        mask = np.hypot((x - .14) * 1.16, (y + .32) * 1.005)
        mask += .025 * np.exp(-x * 8) * smooth(0, .7, y)
        base = blend(colour('75D9AA'), colour('93E4A4'), smooth(-.72, .89, y))
        face = blend(base, colour('FFF6EA'), (1 - smooth(.55, 1.10, mask)) * front)
        blush = np.exp(-((x - .555) / .165) ** 2 - ((y + .467) / .164) ** 2)
        face = blend(face, colour('FF946F'), .46 * blush * front)
        contact = np.hypot((x - .423) / .22, (y + .197) / .263)
        return face * (1 - .044 * front * (1 - smooth(.91, 1.14, contact)))[..., None]
    if tile == 'eye':
        # Inward gaze and curved lid on a convex patch that follows the cheek.
        r = np.hypot((u + .126) / .754, (v + .112) / .891)
        pupil = np.hypot((u + .135) / .431, (v + .124) / .564)
        iris = blend(colour('003C36'), colour('20ECAB'), smooth(.07, -.92, v))
        iris = blend(iris, colour('022921'), smooth(.80, .985, r))
        iris = blend(iris, colour('00241E'), 1 - smooth(.97, 1, pupil))
        sclera = blend(colour('FFFEF9'), colour('CFDCD8'), smooth(.46, .99, v))
        base = blend(iris, sclera, smooth(.99, 1, r))
        line = (1 - smooth(.02, .55, -v)) * smooth(.839, .88, np.hypot(u, v + .12))
        base = blend(base, colour('032F29'), line * smooth(-.29, .50, v))
        base = blend(base, colour('FBFFFF'), 1 - smooth(.197, .212, np.hypot(u + .42, v - .39)))
        return blend(base, colour('C2FFE9'), .91 * (1 - smooth(.058, .069, np.hypot(u - .23, v + .60))))
    if tile == 'smile':
        base = blend(colour('FF7755'), colour('A6321F'), smooth(-.83, .49, v))
        return blend(base, colour('FFB59D'), 1 - smooth(.81, 1, np.hypot(u / .96, (v + .92) / .886)))
    if tile == 'ring':
        return colour('FFFEF1')
    if tile == 'brow':
        return colour('087B4A')
    if tile == 'collar':
        return blend(colour('B9F191'), colour('66BD68'), smooth(-1, 1, v))
    if tile == 'torso':
        base = blend(colour('68DBAD'), colour('52C798'), smooth(-1, .75, v))
        base = blend(base, colour('A8EDAC'), .50 * np.exp(-((v - .05) ** 2 * 4 + u ** 2 * 20)))
        # The head shades the shoulders. Local contact shadows keep the limbs distinct in flat light.
        shoulder = smooth(-.04, .68, v)
        joint = np.exp(-((np.abs(u)-.22)/.087)**2 - ((v-.19)/.30)**2)
        badge = np.hypot(u*1.06, (v-.028)*.55)
        occlusion = .29*shoulder + .13*joint + .16*np.exp(-((badge-.08)/.018)**2)
        return base * (1 - occlusion[..., None] * np.array([1., .79, .67]))
    lo, hi = {'bud': ('8EDFA7', '96E69E'), 'ear': ('73D6A5', 'C4F4AA'),
              'arm': ('95E8B6', '42B990'), 'foot': ('98EBB7', '38A87F')}[tile]
    base = blend(colour(lo), colour(hi), smooth(-.88, .85, v))
    if tile in ('arm', 'foot'):
        distance = v + (.05 if tile == 'arm' else .21)
        return base * (1 - .25*smooth(-.16, .48, distance))[..., None]
    return base


def atlas():
    image = np.zeros((1024, 1024, 3), dtype='uint8')
    for tile, (x, y, w, h) in TILES.items():
        j, i = np.mgrid[:h, :w]
        u = np.clip((i + .5 - w / 2) / (w / 2 - 4), -1, 1)
        v = np.clip((h / 2 - j - .5) / (h / 2 - 4), -1, 1)
        image[y:y+h, x:x+w] = np.rint(paint(tile, u, v))

    def chunk(tag, data):
        return struct.pack('>I', len(data)) + tag + data + struct.pack('>I', zlib.crc32(tag + data))

    payload = b''.join(b'\0' + row.tobytes() for row in image)
    return (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', 1024, 1024, 8, 2, 0, 0, 0)) +
            chunk(b'IDAT', zlib.compress(payload, 9)) + chunk(b'IEND', b''))


def patch(tile, columns, rows, surface, *, flip=False, seam=False):
    """Parametric surface with a uniform packed position/normal/UV layout."""
    v, u = np.mgrid[-1:1:complex(rows+1), -1:1:complex(columns+1)]
    data = surface(u, v)
    pos = np.stack(data[:3], axis=-1)
    if len(data) == 5:
        u, v = data[3:]
    du = np.gradient(pos, axis=1, edge_order=2)
    dv = np.gradient(pos, axis=0, edge_order=2)
    if seam:
        du[:, 0] = du[:, -1] = (pos[:, 1] - pos[:, -2]) / 2
    normals = np.cross(du, dv) * (-1 if flip else 1)
    magnitude = np.linalg.norm(normals, axis=-1, keepdims=True)
    # At the poles the whole last ring contracts to a single point.
    for j, k in [(0, 1), (-1, -2)]:
        if magnitude[j].max() < 1e-12:
            normals[j] = normals[k, :-1].mean(axis=0)
    normals /= np.linalg.norm(normals, axis=-1, keepdims=True)
    if tile == 'bud':
        # Blend leaf shading into the crown at the intersection of their surfaces.
        sphere = pos / np.array([.659, .567, .565])
        radius = np.linalg.norm(sphere, axis=-1)
        adjacent = sphere / np.array([.659, .567, .565])
        adjacent /= np.linalg.norm(adjacent, axis=-1, keepdims=True)
        normals = blend(adjacent, normals, smooth(.96, 1.24, radius))
        normals /= np.linalg.norm(normals, axis=-1, keepdims=True)
    x, y, w, h = TILES[tile]
    uv = np.stack((x + w/2 + u*(w/2-4), y + h/2 - v*(h/2-4)), axis=-1)/1024
    vertices = np.concatenate([pos, normals, uv], axis=-1).reshape(-1, 8)
    assert np.isfinite(vertices).all(), tile
    stride = columns + 1
    offsets = np.arange(len(vertices)).reshape(rows + 1, stride)[:-1, :-1]
    idx = (offsets[..., None] + [0, 1, stride, 1, stride+1, stride]).reshape(-1, 3)
    a, b, c = vertices[idx, :3].transpose(1, 0, 2)
    idx = idx[np.linalg.norm(np.cross(b-a, c-a), axis=-1) > 1e-13]
    return vertices, idx[:, ::-1] if flip else idx


def ovoid(tile, centre, size, taper=0, bend=0, roll=0, detail=16):
    def form(u, v):
        a, t = PI*u, PI/2*v
        y = np.sin(t)
        r = np.cos(t) * (1 - y*taper)
        x = size[0]*r*np.sin(a) + bend*((y+1)*.5)**2
        z = size[2]*r*np.cos(a)
        y = y*size[1]
        s, c = math.sin(math.radians(roll)), math.cos(math.radians(roll))
        return centre[0] + c*x - s*y, centre[1] + s*x + c*y, centre[2] + z
    return patch(tile, detail*2, detail, form, seam=True)


def cheeks(u, v):
    y = np.sin(PI/2*v)
    r = head_radius(y)
    x, z = r*np.sin(PI*u), r*np.cos(PI*u)
    groove = np.exp(-((x + .21 - .44*z) / .29)**2) * smooth(.02, .45, z)
    return .659*x, .567*y - .044*groove*smooth(.46, .86, y), .565*z


def eye(side):
    def dome(u, v):
        # Map a square onto a disc so the whole iris can be edited in a flat UV tile.
        s = u*np.sqrt(1 - .5*v*v)
        t = v*np.sqrt(1 - .5*u*u)
        x = .143*s
        y = .147*t * (1 + .085*t)
        z = head_depth(side*.28+x, y-.119) + .0018 + .022*(1-s*s-t*t)
        return x, y, z, s*side, t
    return patch('eye', 24, 24, dome)


def smile(u, v):
    # The corners tuck upward. All points track the chin, also in profile.
    spread = np.sqrt(1 - .999*u*u)
    x = .071*u
    y = -.319 + .041*u*u + (.045 - .009*u*u)*spread*v
    return x, y, head_depth(x, y) + .0045


def eyebrow(side):
    def arch(u, v):
        x = side*.258 + .052*u
        y = .16 + .017*(1-u*u) - side*.007*u + .014*v*np.sqrt(1-.998*u*u)
        return x, y, head_depth(x, y) + .004 + .005*(1-v*v)*(1-u*u)
    return patch('brow', 16, 5, arch)


def torso_depth(x, y):
    v = (y - .475) / .35
    radius = np.sqrt(np.maximum(0, 1-v*v)) * (1-.228*v)
    return .298 * np.sqrt(np.maximum(0, radius**2 - (x/.342)**2))


def ring(u, v):
    a, b = PI*u, PI*v
    radius = .079 + .0115*np.cos(b)
    x, y = radius*np.cos(a), radius*np.sin(a)
    return x, .492+y, torso_depth(x, .492+y) + .0095 + .0115*np.sin(b)


def scarf_leaf(u, v):
    x = .123*u
    y = .654 + .084*np.hypot(u, .14) + .024*(v+1)
    return x, y, torso_depth(x, y) + .006


def sculpt():
    # Each part has its own origin for motion, expressions or hiding under headwear.
    yield 'Body', (0, 0, 0), [
        ovoid('torso', (0, .475, 0), (.342, .35, .298), .228, detail=24),
        patch('collar', 16, 6, scarf_leaf),
        patch('ring', 48, 10, ring, seam=True),
    ]
    face = [patch('head', 76, 48, cheeks, seam=True), patch('smile', 22, 8, smile)]
    for s in (-1, 1):
        face += [eyebrow(s), ovoid('ear', (.578*s, -.27, .115),
                                   (.111, .218, .114), .022, .02*s, -36*s)]
    yield 'Head', (0, 1.325, 0), face
    yield 'Leaves', (0, 0, 0), [
        ovoid('bud', (-.252, .425, -.115), (.191, .39, .195), .505, -.005, 2, 20),
        ovoid('bud', (.285, .385, -.123), (.189, .292, .184), .46, .08, 0, 20),
        ovoid('bud', (-.043, .471, .071), (.284, .471, .261), .42, .218, -2, 26),
    ]
    for s, side in [(-1, 'L'), (1, 'R')]:
        yield 'Eye'+side, (.28*s, -.119, 0), [eye(s)]
        yield 'Arm'+side, (.208*s, .642, .022), [
            ovoid('arm', (0, -.165, 0), (.096, .261, .108), .145, .011*s)]
        yield 'Foot'+side, (.162*s, .238, -.005), [
            ovoid('foot', (.011*s, -.104, .01), (.131, .204, .136), -.26)]


def rotation(roll, yaw=0, pitch=0):
    """Quaternion for Ry * Rz * Rx, in glTF xyzw order."""
    a, b, c = [math.radians(angle)/2 for angle in (roll, yaw, pitch)]
    sr, sy, sp = math.sin(a), math.sin(b), math.sin(c)
    cr, cy, cp = math.cos(a), math.cos(b), math.cos(c)
    return [cy*cr*sp+sy*sr*cp, sy*cr*cp+cy*sr*sp,
            cy*sr*cp-sy*cr*sp, cy*cr*cp-sy*sr*sp]


class Model:
    def __init__(self):
        self.bin = bytearray()
        self.views, self.accessors, self.meshes = [], [], []
        self.nodes = [dict(name='Xiaoheling', children=[], rotation=rotation(0, -12))]
        self.animations = []

    def block(self, data, **args):
        self.bin.extend(bytes(-len(self.bin) % 4))
        self.views.append(dict(buffer=0, byteOffset=len(self.bin), byteLength=len(data), **args))
        self.bin.extend(data)
        return len(self.views)-1

    def accessor(self, view, array, kind, offset=0, component=5126):
        self.accessors.append(dict(bufferView=view, byteOffset=offset, componentType=component,
                                   count=len(array), type=kind, min=array.min(axis=0).reshape(-1).tolist(),
                                   max=array.max(axis=0).reshape(-1).tolist()))
        return len(self.accessors)-1

    def geometry(self):
        for name, origin, parts in sculpt():
            verts, indices, offset = [], [], 0
            for vertices, triangles in parts:
                verts.append(vertices)
                indices.append(triangles + offset)
                offset += len(vertices)
            assert offset < 65536
            v = np.vstack(verts).astype('<f4')
            f = np.vstack(indices).reshape(-1).astype('<u2')
            buf = self.block(v.tobytes(), target=34962, byteStride=32)
            attrib = dict(POSITION=self.accessor(buf, v[:, :3], 'VEC3'),
                          NORMAL=self.accessor(buf, v[:, 3:6], 'VEC3', 12),
                          TEXCOORD_0=self.accessor(buf, v[:, 6:], 'VEC2', 24))
            ib = self.block(f.tobytes(), target=34963)
            index = self.accessor(ib, f, 'SCALAR', component=5123)
            primitive = dict(attributes=attrib, indices=index, material=int(name.startswith('Eye')))
            node = dict(name=name, translation=origin, mesh=len(self.meshes))
            self.meshes.append(dict(name=name, primitives=[primitive]))
            parent = head if name.startswith('Eye') or name == 'Leaves' else self.nodes[0]
            parent.setdefault('children', []).append(len(self.nodes))
            if name == 'Head':
                head = node
                node['rotation'] = rotation(10, -2, -1)
            elif name.startswith('Arm'):
                node['rotation'] = rotation(53 if name.endswith('R') else -53)
            elif name.startswith('Foot'):
                node['rotation'] = rotation(30 if name.endswith('R') else 17, 0, 15)
            self.nodes.append(node)

    def clip(self, wave=False):
        samplers, channels = [], []

        def track(node, path, times, values):
            frames = np.asarray(times, dtype='<f4')
            poses = np.asarray(values, dtype='<f4')
            src = self.accessor(self.block(frames.tobytes()), frames, 'SCALAR')
            dest = self.accessor(self.block(poses.tobytes()), poses, 'VEC4' if path == 'rotation' else 'VEC3')
            channels.append(dict(sampler=len(samplers), target=dict(node=node, path=path)))
            samplers.append(dict(input=src, output=dest))

        length = 2 if wave else 4
        times = np.linspace(0, length, 49)
        phase = times*2*PI/length
        bob = np.sin(phase)
        for i, item in enumerate(self.nodes):
            name = item['name']
            side = 1 if name.endswith('R') else -1
            if name == 'Xiaoheling':
                track(i, 'translation', times, [(0, .055*b, 0) for b in bob])
            if name == 'Head':
                track(i, 'rotation', times, [rotation(10+b*2, -2+math.sin(a)*3, -1+2*b)
                                             for b, a in zip(bob, phase+.6)])
            if name.startswith('Arm'):
                lift = (1-np.cos(phase))*.5*(75+16*np.sin(phase*4)) if wave and side == 1 else 0
                track(i, 'rotation', times, [rotation(angle*side) for angle in 53+8*bob+lift])
            if name.startswith('Foot'):
                track(i, 'rotation', times, [rotation(23.5+6.5*side+b*4, 0, 15+side*b*6) for b in bob])
            if name.startswith('Eye'):
                t = length*.74
                track(i, 'scale', [0, t-.09, t, t+.08, length], [(1, h, 1) for h in (1, 1, .06, 1, 1)])
        self.animations.append(dict(name='Wave' if wave else 'Idle', channels=channels, samplers=samplers))

    def save(self, path):
        view = self.block(atlas())
        materials = [dict(name=name, pbrMetallicRoughness=dict(baseColorTexture=dict(index=0),
                          metallicFactor=0, roughnessFactor=roughness))
                     for name, roughness in [('Mint satin', .65), ('Jade eyes', .27)]]
        doc = dict(asset=dict(version='2.0', generator='ReHealth / Xiaoheling'), scene=0,
                   scenes=[dict(name='ReHealth', nodes=[0])], nodes=self.nodes, meshes=self.meshes,
                   accessors=self.accessors, bufferViews=self.views, buffers=[dict(byteLength=len(self.bin))],
                   animations=self.animations, materials=materials, textures=[dict(source=0)],
                   images=[dict(name='Xiaoheling', mimeType='image/png', bufferView=view)])
        data = json.dumps(doc, separators=(',', ':'), allow_nan=False).encode()
        data += b' ' * (-len(data) % 4)
        self.bin.extend(bytes(-len(self.bin) % 4))
        with path.open('wb') as handle:
            handle.write(struct.pack('<4sIII4s', b'glTF', 2, 28+len(data)+len(self.bin), len(data), b'JSON'))
            handle.write(data)
            handle.write(struct.pack('<I4s', len(self.bin), b'BIN\0'))
            handle.write(self.bin)
        print(path.name, path.stat().st_size, 'bytes,', sum(x['byteLength']//6 for x in self.views
                                                      if x.get('target') == 34963), 'triangles')


if __name__ == '__main__':
    model = Model()
    model.geometry()
    model.clip()
    model.clip(wave=True)
    model.save(OUT)
