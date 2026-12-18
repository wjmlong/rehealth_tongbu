"""Offline surface repair for the Meshy Sproutling mesh, in head coordinates."""
import numpy as np


def smooth(a, b, value):
    t = np.clip((value - a)/(b - a), 0, 1)
    return t*t*(3 - 2*t)


def rear_shell(points):
    # Fit the low-frequency radius of the skull. Normalised directions make
    # the fit well behaved near the sides, where a z(x, y) fit is vertical.
    x, y, z = points.T
    origin = np.array([.004, .035, -.002])
    ray = points-origin
    radius = np.linalg.norm(ray, axis=1)
    unit = ray/radius[:, None]
    i, j, k = unit.T
    basis = np.column_stack((np.ones_like(i), i, j, k, i*j, i*k, j*k, i*i, j*j,
                             i*i*j, j*j*j, j*j*k, i*i*k))
    # Exclude the leaf roots, neck and the swept-back ear rims.
    ear = smooth(-.05, .065, z) * smooth(-.025, -.15, y) * smooth(.48, .61, abs(x))
    amount = smooth(.32, .03, z)*smooth(-.535, -.36, y)*smooth(.55, .30, y)*(1-ear)
    sample = (amount > .75) & (z < .12)
    estimate = np.linalg.lstsq(basis[sample], radius[sample], rcond=None)[0]
    # Ease out at the three sprout roots rather than reshaping their creases.
    delta = basis @ estimate - radius
    amount *= 1 - smooth(.016, .06, abs(delta))*smooth(.26, .44, y)
    return points + unit * (amount*delta)[:, None]


def polish(points, faces):
    # Each directed edge occurs once on this closed mesh. Use paired passes
    # to suppress ripples without shrinking the hands, ears or feet.
    src, dst = faces.ravel(), np.roll(faces, -1, axis=1).ravel()
    degree = np.bincount(src)[:, None]

    def average(values):
        return np.column_stack([np.bincount(src, col[dst]) for col in values.T])/degree

    x, y, z = points.T
    face = smooth(.27, .43, z)*smooth(.68, .45, abs(x))*smooth(.49, .29, y)*smooth(-.55, -.42, y)
    mobile = (1-face)*(1-.77*smooth(.42, .78, y))
    work = rear_shell(points)
    for _ in range(21):
        for step in (.51, -.5):
            work += (step*mobile)[:, None]*(average(work)-work)

    # Recompute before splitting the neck or sprout seam so both sides
    # receive identical normals, then soften only the unprotected highlights.
    a, b, c = work[faces].transpose(1, 0, 2)
    cross = np.cross(b-a, c-a)
    orig_a, orig_b, orig_c = points[faces].transpose(1, 0, 2)
    if np.any((cross * np.cross(orig_b-orig_a, orig_c-orig_a)).sum(axis=1) <= 0):
        raise ValueError('Surface repair inverted a triangle')
    normals = np.zeros_like(work)
    for corner in faces.T:
        np.add.at(normals, corner, cross)
    normals /= np.linalg.norm(normals, axis=1, keepdims=True)
    for _ in range(5):
        normals += (.65*mobile)[:, None]*(average(normals)-normals)
    normals /= np.linalg.norm(normals, axis=1, keepdims=True)
    return work, normals
