#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <mms_metro:veil_info.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV2;

layout(location = 0) out float sphericalDistance;
layout(location = 1) out float cylindricalDistance;
layout(location = 2) out vec4 vertexColor;
layout(location = 3) out vec2 texCoord0;

const float BLOCK_LIGHT_FACTOR = 1.4;

const float FULL_LIGHT = 240.0;

float brightness(float level) {
    return level / (4.0 - 3.0 * level);
}

vec3 lightColor(vec2 level) {
    float flare = 2.0 * level.x - 1.0;

    vec3 blockTint = mix(BlockLightTint, vec3(1.0), 0.9 * flare * flare);

    vec3 color = AmbientColor;

    color += SkyLightColor * brightness(level.y) * SkyLightFactor;

    color += blockTint * brightness(level.x) * BLOCK_LIGHT_FACTOR;

    color = clamp(color, 0.0, 1.0);

    float strongest = max(max(color.r, color.g), max(color.b, 0.001));

    vec3 lifted = color * (1.0 - pow(1.0 - strongest, 4.0)) / strongest;

    return mix(color, lifted, Brightness);
}

void main() {
    vec4 position = ModelViewMat * vec4(Position, 1.0);

    gl_Position = ProjMat * position;

    float height = dot(position.xyz, ModelViewMat[1].xyz);

    sphericalDistance = length(position.xyz);

    float across = sqrt(max(sphericalDistance * sphericalDistance - height * height, 0.0));

    cylindricalDistance = max(across, abs(height));

    vertexColor = vec4(Color.rgb * lightColor(vec2(UV2) / FULL_LIGHT), Color.a);

    texCoord0 = UV0;
}
