#version 150

// A lens in focus at one distance: everything else is spread over a disc as wide as it is out of focus. Sixteen and twelve points round two rings; a point
// that is sharp itself, and nearer, does not bleed into what is behind it.

uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;
uniform vec2 InSize;
uniform float Focus;
uniform float Soft;
uniform float Far;

in vec2 texCoord;
out vec4 fragColor;

const float NEAR = 0.05;

float blocks(vec2 at) {
    float z = texture(DepthSampler, at).r * 2.0 - 1.0;
    return 2.0 * NEAR * Far / (Far + NEAR - z * (Far - NEAR));
}

// the disc's size, as a part of the picture's height
float disc(float d) {
    float off = abs(d - Focus) / max(d, 0.2);
    return min(off * Soft * 0.016, 0.013) * smoothstep(0.06, 0.22, off);
}

void main() {
    vec4 here = texture(DiffuseSampler, texCoord);
    float deep = blocks(texCoord), own = disc(deep);
    vec3 sum = here.rgb;
    float all = 1.0;
    vec2 shape = vec2(InSize.y / InSize.x, 1.0);
    for (int i = 0; i < 28; i++) {
        bool outer = i < 16;
        float a = float(i) * (outer ? 0.3926991 : 0.5235988), r = outer ? 1.0 : 0.55;
        // a near thing out of focus spreads over what is sharp behind it: looked for as wide as the widest disc
        vec2 way = vec2(cos(a), sin(a)) * shape * r;
        vec2 p = texCoord + way * max(own, 0.0035 * Soft);
        float d = blocks(p), size = disc(d);
        float k = d < deep - 0.3 ? smoothstep(0.0, 0.0035, size) : own > 0.0005 ? 1.0 : 0.0;
        sum += texture(DiffuseSampler, p).rgb * k;
        all += k;
    }
    fragColor = vec4(sum / all, 1.0);
}
