precision highp float;
varying vec3 local;
varying vec3 surfaceNormal;
uniform vec3 tint;
uniform float night;
uniform int material;
uniform float glow;

float spot(vec2 p, vec2 center, float radius) {
    return 1. - smoothstep(radius - .025, radius + .025, distance(p, center));
}

void main() {
    vec3 n = normalize(surfaceNormal);
    vec3 sun = normalize(vec3(-.53, .76, .54));
    vec3 cream = vec3(1., .986, .884);
    float key = clamp(dot(n,sun) * .55 + .55, 0., 1.);
    float edge = pow(1.-clamp(n.z, 0., 1.), 3.);
    float bounce = smoothstep(.05, 1., -n.y);
    float sheen = max(0.,dot(n,normalize(sun + vec3(0.,0.,1.))));
    vec3 albedo = tint;
    if (material == 1) {
        // The ivory face is part of the head surface. Its soft heart-shaped edge wraps around the jaw.
        vec2 cheek = vec2(abs(local.x),local.y);
        float face = length((cheek - vec2(.095,-.29))*vec2(1.22,1.23));
        face += .065*exp(-cheek.x*10.);
        albedo = mix(tint,cream,(1.-smoothstep(.59,1.01,face))*smoothstep(-.1,.38,local.z));
        vec2 blush = (cheek - vec2(.57,-.37))*vec2(4.2,5.3);
        albedo = mix(albedo,vec3(1.,.55,.41),.45*exp(-dot(blush,blush))*step(.1,local.z));
        albedo *= 1. - .11*smoothstep(.68,1.,local.y);
    } else if (material == 2) {
        // Glass eye, deep limbal ring, teal iris, pupil and two studio catchlights.
        vec2 p = local.xy;
        float r = length(p);
        vec3 iris = mix(vec3(.016,.18,.155), vec3(.11,.84,.61), smoothstep(-.05,.92,-p.y));
        iris *= 1. - .83*smoothstep(.76,.96,r);
        iris = mix(vec3(.012,.068,.085), iris, smoothstep(.58,.64,length((p-vec2(0.,.14))*vec2(1.02,.91))));
        iris += vec3(.14,.24,.21)*smoothstep(.05,.95,p.y);
        iris = mix(iris,vec3(1.),spot(p,vec2(-.285,.395),.245));
        iris = mix(iris,cream,spot(p,vec2(.385,-.315),.1));
        gl_FragColor = vec4(iris,1.);
        return;
    } else if (material == 3) {
        // Chin occlusion on the pear-shaped body.
        albedo *= 1. - .38*smoothstep(.16,.88,local.y);
        albedo *= 1. - .075*smoothstep(.68,.99,abs(local.x));
        albedo += vec3(.11,.10,.055)*exp(-12.*dot(local.xy,local.xy))*max(local.z,0.);
        albedo = mix(albedo,cream,.18*max(0.,local.z));
    } else if (material == 4) {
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
    vec3 color = albedo * mix(shadow,lit,key);
    color += vec3(1.,.77,.43)*(.105*bounce + .136*pow(sheen,18.));
    color += vec3(1.,.99,.95)*.085*pow(sheen,84.);
    color += edge * mix(vec3(.39,.305,.148), vec3(.18,.34,.48),night);
    color += .20 * pow(max(0.,dot(n,normalize(vec3(.72,.56,-.38)))), 3.)*vec3(.69,.95,1.);
    if (material == 1 && local.z > 0.) {
        // Smile and tongue follow the curvature of the chin, including at profile angles.
        vec2 p = vec2(local.x / .135, local.y + .467);
        float top = .036 * p.x*p.x;
        float bottom = mix(-.117, .036, p.x*p.x);
        float smile = 1. - smoothstep(-.009,.009,max(p.y-top, bottom-p.y));
        vec3 lip = mix(vec3(.93,.41,.26), vec3(.52,.172,.092), smoothstep(-.09,.025,p.y));
        lip = mix(lip,vec3(1.,.616,.524), 1.-smoothstep(.64,.76,length(vec2(p.x,(p.y+.125)*9.))));
        color = mix(color,lip,smile);
        // Soft contact shadows where the glass eyes meet the face.
        vec2 eye = vec2(abs(local.x)-.36,local.y+.17) / vec2(.219,.29);
        color *= 1.-.105*(1.-smoothstep(.87,1.26,length(eye)));
    }
    if (material == 3 && local.z > 0.) {
        // Center the lit heart inside the physical ring on the chest.
        vec2 heart = vec2(abs(local.x) * 6., (local.y - .01) * 7.);
        heart.y -= .52 * sqrt(heart.x);
        float light = 1. - smoothstep(.66,.79,length(heart + vec2(0.,.34)));
        color = mix(color, vec3(1.,1.,.92), light * .94);
    }
    gl_FragColor = vec4(color,1.);
}
