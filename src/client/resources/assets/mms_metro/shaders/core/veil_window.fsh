#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D MaskSampler;
uniform sampler2D ViewSampler;

layout(location = 0) out vec4 fragColor;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);

    if (texelFetch(MaskSampler, pixel, 0).r <= gl_FragCoord.z) {
        discard;
    }

    fragColor = vec4(texelFetch(ViewSampler, pixel, 0).rgb, 1.0);
}
