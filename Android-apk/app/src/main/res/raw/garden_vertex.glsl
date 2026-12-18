uniform mat4 model;
uniform mat4 projection;
uniform vec3 radii;
attribute vec3 position;
attribute vec3 normal;
attribute vec2 texcoord;
varying vec2 uv;
varying vec3 local;
varying vec3 surfaceNormal;

void main() {
    uv = texcoord;
    local = position;
    surfaceNormal = mat3(model) * (normal / radii);
    gl_Position = projection * model * vec4(position * radii, 1.);
}
