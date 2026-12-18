uniform mat4 model;
uniform mat4 projection;
uniform vec3 radii;
uniform mat4 bones[6];
attribute vec3 joints;
attribute vec3 weights;
attribute vec3 position;
attribute vec3 normal;
attribute vec2 texcoord;
varying vec2 uv;
varying vec3 local;
varying vec3 surfaceNormal;

void main() {
    uv = texcoord;
    local = position;
    vec4 p = vec4(position * radii, 1.);
    vec3 n = normal / radii;
    if (weights.x + weights.y + weights.z > .5) {
        mat4 skin = bones[int(joints.x)] * weights.x
                  + bones[int(joints.y)] * weights.y
                  + bones[int(joints.z)] * weights.z;
        p = skin * p;
        n = mat3(skin) * n;
    }
    surfaceNormal = mat3(model) * n;
    gl_Position = projection * model * p;
}
