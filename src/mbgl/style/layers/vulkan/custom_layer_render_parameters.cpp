// Include this before including custom_layer_render_parameters as custom_layer_render_parameters needs to be
// "lightweight". It shouldn't touch the full <mbgl/vulkan/renderer_backend.hpp> as it brings the whole new big
#include <mbgl/vulkan/renderer_backend.hpp>
#include <mbgl/vulkan/context.hpp>
#include <mbgl/style/layers/vulkan/custom_layer_render_parameters.hpp>
#include <mbgl/renderer/paint_parameters.hpp>
#include <mbgl/vulkan/command_encoder.hpp>
#include <mbgl/vulkan/render_pass.hpp>
#include <mbgl/vulkan/renderable_resource.hpp>

#include <algorithm>

namespace mbgl {
namespace style {
namespace vulkan {

CustomLayerRenderParameters::CustomLayerRenderParameters(const mbgl::PaintParameters& paintParameters)
    : mbgl::style::CustomLayerRenderParameters(paintParameters),
      dispatcher(static_cast<mbgl::vulkan::RendererBackend&>(paintParameters.backend).getDispatcher()) {
    auto& backend = static_cast<mbgl::vulkan::RendererBackend&>(paintParameters.backend);
    device = backend.getDevice().get();
    auto& context = backend.getContext<mbgl::vulkan::Context>();
    commandBuffer = context.getCommandBuffer().get();

    graphicsQueue = backend.getGraphicsQueue();
    graphicsQueueFamilyIndex = static_cast<uint32_t>(std::max(0, backend.getGraphicsQueueIndex()));
    frameResourceIndex = context.getCurrentFrameResourceIndex();
    maxFramesInFlight = backend.getMaxFrames();
    flightFrameFence = context.getCurrentFrameFence().get();
    frameCounter = context.getFrameCounter();

    const auto& renderable = paintParameters.backend.getDefaultRenderable();
    const auto& resource = renderable.getResource<mbgl::vulkan::RenderableResource>();
    renderPass = resource.getRenderPass().get();
    screenPreRotationRadiansClockwise = resource.getRotation();
    framebufferExtent = resource.getExtent();
}

} // namespace vulkan
} // namespace style
} // namespace mbgl
