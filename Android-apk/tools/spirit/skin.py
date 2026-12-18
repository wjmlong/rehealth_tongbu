"""Skin weights for the intact Meshy torso, arms and feet."""
import numpy as np

from mesh_head import unalign
from surface import smooth


# The original sculpt leans to one side. Hinge positions are measured on
# the unposed source, then converted into the same space as the body.
PIVOTS = {
    'ArmL': (-.163, -.350, .058),
    'ArmR': (.215, -.331, .051),
    'FootL': (-.095, -.704, .055),
    'FootR': (.204, -.688, .055),
}


def influences(vertices, faces, skin_count):
    """Interleaved glTF u8 joints and normalised u8 weights, three active slots."""
    x, y, _ = unalign(vertices[:skin_count]).T
    # Follow the oblique crease at each armpit and the line of the hips.
    left = smooth(-.035, .062, -x-.164+.45*(y+.35))*smooth(-.68, -.584, y)
    right = smooth(-.035, .062, x-.212+.43*(y+.32))*smooth(-.59, -.509, y)
    legs = smooth(-.651, -.816, y)
    split = smooth(.039, .099, x)
    weights = np.column_stack([left, right, legs*(1-split), legs*split])

    # Diffuse over connected edges so touching surfaces do not pull each
    # other along. Collar and badge are separate patches on the chest.
    src, dst = faces.ravel(), np.roll(faces, -1, axis=1).ravel()
    degree = np.bincount(src)[:, None]
    for _ in range(10):
        weights = np.column_stack([np.bincount(src, col[dst]) for col in weights.T])/degree

    # The neck boundary is shared with the rigid head. Apply the same falloff
    # to the projected collar and badge so they track the underlying surface.
    neck = np.rint(255*smooth(-.728, -.539, vertices[:, 1])).astype(int)
    packed = np.zeros((len(vertices), 8), dtype=np.uint8)
    packed[:, 1] = 1
    packed[:skin_count, 2] = 2 + weights.argmax(axis=1)
    packed[:, 5] = neck
    packed[:skin_count, 6] = np.rint((255-neck[:skin_count])*weights.max(axis=1))
    packed[:, 4] = 255 - packed[:, 5] - packed[:, 6]
    packed[:, :4][packed[:, 4:] == 0] = 0
    return packed
