#version 150

// What is bright in the picture, gathered into a small one (the average of what each of its pixels covers).

uniform sampler2D DiffuseSampler;
uniform vec2 OutSize;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec3 sum = vec3(0.0);
    for (int i = 0; i < 9; i++) {
        vec3 s = texture(DiffuseSampler, texCoord + (vec2(float(i % 3), float(i / 3)) - 1.0) / 3.0 / OutSize).rgb;
        sum += s * smoothstep(0.45, 0.95, dot(s, vec3(0.2126, 0.7152, 0.0722)));
    }
    fragColor = vec4(sum / 9.0, 1.0);
}
