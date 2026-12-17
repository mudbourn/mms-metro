#version 330
#extension GL_ARB_separate_shader_objects : require

#include <mms_metro:veil_info.glsl>
#include <mms_metro:veil_test.glsl>

layout(location = 0) in vec3 viewPosition;
layout(location = 1) in vec3 viewUp;

layout(location = 0) out vec4 fragColor;

const float HORIZON = 0.3;

void main() {
    if (isOutsideWindow()) {
        discard;
    }

    float height = dot(normalize(viewPosition), normalize(viewUp));

    fragColor = vec4(mix(FogColor, SkyColor, smoothstep(0.0, HORIZON, height)), 1.0);
}
