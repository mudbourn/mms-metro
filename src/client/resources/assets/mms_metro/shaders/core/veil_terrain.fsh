#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:texture_sampling.glsl>
#include <mms_metro:veil_info.glsl>
#include <mms_metro:veil_test.glsl>

uniform sampler2D WindowDepthSampler;
uniform sampler2D Sampler0;

layout(location = 0) in float sphericalDistance;
layout(location = 1) in float cylindricalDistance;
layout(location = 2) in vec4 vertexColor;
layout(location = 3) in vec2 texCoord0;

layout(location = 0) out vec4 fragColor;

float fogAmount(float distance, float start, float end) {
    return clamp((distance - start) / max(end - start, 0.001), 0.0, 1.0);
}

void main() {
    vec4 color = sampleNearest(Sampler0, texCoord0, 1.0 / vec2(textureSize(Sampler0, 0)));

    float windowDepth = texelFetch(WindowDepthSampler, ivec2(gl_FragCoord.xy), 0).r;

    if (color.a < ALPHA_CUTOUT || gl_FragCoord.z >= windowDepth || isOutsideWindow()) {
        discard;
    }

    float air = fogAmount(sphericalDistance, FogStart, FogEnd);

    float edge = fogAmount(cylindricalDistance, EdgeStart, EdgeEnd);

    color *= vertexColor;

#ifdef FILL_BEHIND
    if (!gl_FrontFacing) {
        color = vec4(0.0, 0.0, 0.0, 1.0);
    }
#endif

    fragColor = vec4(mix(color.rgb, FogColor, max(air, edge)), color.a);
}
