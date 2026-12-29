// Include this before including custom_layer_render_parameters as custom_layer_render_parameters needs to be
// "lightweight". It shouldn't touch the full <mln/vulkan/renderer_backend.hpp> as it brings the whole new big
#include <mln/vulkan/renderer_backend.hpp>
#include <mln/vulkan/context.hpp>
#include <mln/style/layers/vulkan/custom_layer_render_parameters.hpp>
#include <mln/renderer/paint_parameters.hpp>
#include <mln/vulkan/command_encoder.hpp>
#include <mln/vulkan/render_pass.hpp>
#include <mln/vulkan/renderable_resource.hpp>

#include <algorithm>

namespace mln {
namespace style {
namespace vulkan {

CustomLayerRenderParameters::CustomLayerRenderParameters(const mln::PaintParameters& paintParameters)
    : mln::style::CustomLayerRenderParameters(paintParameters),
      dispatcher(static_cast<mln::vulkan::RendererBackend&>(paintParameters.backend).getDispatcher()) {
    auto& backend = static_cast<mln::vulkan::RendererBackend&>(paintParameters.backend);
    device = backend.getDevice().get();
    auto& context = backend.getContext<mln::vulkan::Context>();
    commandBuffer = context.getCommandBuffer().get();

    // D-ICE fork: frame lifecycle handles for hosts that submit their own work
    graphicsQueue = backend.getGraphicsQueue();
    graphicsQueueFamilyIndex = static_cast<uint32_t>(std::max(0, backend.getGraphicsQueueIndex()));
    frameResourceIndex = context.getCurrentFrameResourceIndex();
    maxFramesInFlight = backend.getMaxFrames();
    flightFrameFence = context.getCurrentFrameFence().get();
    frameCounter = context.getFrameCounter();

    const auto& renderable = paintParameters.backend.getDefaultRenderable();
    const auto& resource = renderable.getResource<mln::vulkan::RenderableResource>();
    renderPass = resource.getRenderPass().get();
    screenPreRotationRadiansClockwise = resource.getRotation();
    framebufferExtent = resource.getExtent();
}

} // namespace vulkan
} // namespace style
} // namespace mln
