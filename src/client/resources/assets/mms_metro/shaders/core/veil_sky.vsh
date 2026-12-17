#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec3 Position;

layout(location = 0) out vec3 viewPosition;
layout(location = 1) out vec3 viewUp;

void main() {
    vec4 position = ModelViewMat * vec4(Position, 1.0);

    gl_Position = ProjMat * position;

    viewPosition = position.xyz;
    viewUp = ModelViewMat[1].xyz;
}
