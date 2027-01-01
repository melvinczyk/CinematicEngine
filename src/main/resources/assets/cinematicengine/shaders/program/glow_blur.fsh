#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 Dir;

in vec2 texCoord;
in vec2 oneTexel;
out vec4 fragColor;

void main() {
    vec3 sum = vec3(0.0);
    float all = 0.0;
    for (int i = -6; i <= 6; i++) {
        float k = exp(-float(i * i) / 24.0);
        sum += texture(DiffuseSampler, clamp(texCoord + oneTexel * Dir * float(i), 0.002, 0.998)).rgb * k;
        all += k;
    }
    fragColor = vec4(sum / all, 1.0);
}
