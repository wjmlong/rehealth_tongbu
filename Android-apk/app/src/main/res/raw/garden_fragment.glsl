precision highp float;
varying vec3 local;
varying vec3 surfaceNormal;
uniform vec3 tint;
uniform float night;
uniform int material;
uniform float glow;

varying vec2 uv;
uniform sampler2D atlas;

void main() {
    vec3 n = normalize(surfaceNormal);
    vec3 sun = normalize(vec3(-.53, .76, .54));
    float key = clamp(dot(n,sun) * .55 + .55, 0., 1.);
    float edge = pow(1.-clamp(n.z, 0., 1.), 3.);
    float bounce = smoothstep(.05, 1., -n.y);
    float sheen = max(0.,dot(n,normalize(sun + vec3(0.,0.,1.))));
    if (material == 1 || material == 2) {
        vec3 base = texture2D(atlas, uv).rgb * tint;
        if (material == 2) {
            gl_FragColor = vec4(base + .04 * pow(sheen, 46.), 1.);
            return;
        }
        vec3 ambient = mix(vec3(.535,.727,.79), vec3(.44,.63,.80), night);
        vec3 day = mix(vec3(1.14,1.058,.986), vec3(.956,1.,1.10), night);
        vec3 skin = base * mix(ambient, day, key);
        skin += vec3(1., .87, .69) * (.111 * bounce + .085 * pow(sheen, 24.));
        // Warm window light on the left and cooler sky light along the right edge.
        float rim = max(0., dot(n, normalize(vec3(-.87, .44, -.12))));
        skin += mix(vec3(.29,.167,.041), vec3(.11,.13,.27), night) * pow(rim, 5.);
        skin += edge * mix(vec3(.12,.14,.09), vec3(.095,.21,.36), night);
        skin += vec3(.48,.95,1.) * .21 * pow(max(0.,dot(n,normalize(vec3(.75,.58,-.4)))), 4.);
        gl_FragColor = vec4(skin, 1.);
        return;
    }
    if (material == 4) {
        gl_FragColor = vec4(tint*glow,1.);
        return;
    } else if (material == 5) {
        if (local.z < 0.) discard;
        float opacity = glow * pow(max(0.,1.-dot(local.xy,local.xy)), 2.);
        gl_FragColor = vec4(tint*opacity,opacity);
        return;
    }
    vec3 shadow = vec3(.47,.695,.79) - night*vec3(.08,.1,.0);
    vec3 lit = mix(vec3(1.095,1.034,.94),vec3(.94,.966,1.065),night);
    vec3 color = tint * mix(shadow,lit,key);
    color += vec3(1.,.77,.43)*(.105*bounce + .136*pow(sheen,18.));
    color += vec3(1.,.99,.95)*.085*pow(sheen,84.);
    color += edge * mix(vec3(.39,.305,.148), vec3(.18,.34,.48),night);
    color += .20 * pow(max(0.,dot(n,normalize(vec3(.72,.56,-.38)))), 3.)*vec3(.69,.95,1.);
    gl_FragColor = vec4(color,1.);
}
