#version 150

// A film's grade. Pictures.grade (the offline preview) does the same sums: change both.

uniform sampler2D DiffuseSampler;
uniform sampler2D GlowSampler;
uniform vec2 InSize;
uniform float Saturation;
uniform float Contrast;
uniform float Exposure;
uniform float Warmth;
uniform float Lift;
uniform float Glow;
uniform float Grain;
uniform float Seed;

in vec2 texCoord;
out vec4 fragColor;

const vec3 EYE = vec3(0.2126, 0.7152, 0.0722);

float hash(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }

void main() {
    vec3 c = texture(DiffuseSampler, texCoord).rgb;
    c += (1.0 - c) * texture(GlowSampler, texCoord).rgb * Glow * 0.7;
    c *= Exposure;
    c = mix(vec3(dot(c, EYE)), c, Saturation);
    c *= vec3(1.0 + 0.22 * Warmth, 1.0 + 0.03 * Warmth, 1.0 - 0.24 * Warmth);
    c = (c - 0.5) * Contrast + 0.5;
    c = Lift + max(c, 0.0) * (1.0 - Lift);
    if (Grain > 0.001) c += (hash(floor(texCoord * InSize / 1.5) + fract(Seed * 0.317) * 91.0) - 0.5) * Grain * 0.16;
    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
