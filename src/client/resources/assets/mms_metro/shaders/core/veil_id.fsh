#version 330
#extension GL_ARB_separate_shader_objects : require

#include <mms_metro:veil_info.glsl>

uniform sampler2D MaskSampler;

layout(location = 0) out vec4 fragColor;

void main() {
    float glassDepth = texelFetch(MaskSampler, ivec2(gl_FragCoord.xy), 0).r;

    float id = glassDepth > gl_FragCoord.z ? WindowId / 255.0 : 0.0;

    fragColor = vec4(id, 0.0, 0.0, 1.0);
}
