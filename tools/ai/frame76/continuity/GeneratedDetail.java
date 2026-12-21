package haihou.frame.continuity;

import io.homo.superresolution.core.graphics.impl.texture.TextureFormat;
import io.homo.superresolution.core.graphics.vulkan.VulkanDevice;
import io.homo.superresolution.core.graphics.vulkan.VulkanTexture;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;

import java.io.IOException;
import java.nio.LongBuffer;
import static org.lwjgl.vulkan.VK10.*;

/** Optional transfer-source replacement for the single SR presentation queue.
 * Never write the provider's image, the next real frame or the history. */
public final class GeneratedDetail {
    private static final System.Logger LOG=System.getLogger("HaihouFrame");
    private static GeneratedDetail current;
    private static boolean failed;
    private final VkDevice device;
    private final int width,height;
    private final long[] images=new long[2], views=new long[2], memory=new long[2];
    private long layout,pipeline,descriptors,pool,set;

    private GeneratedDetail(VulkanDevice context,int w,int h) {
        device=context.getVkDevice();
        width=w;
        height=h;
    }

    public static long select(VulkanTexture tex,VulkanDevice ctx,VkCommandBuffer cmd,boolean generated) {
        if (!generated || failed || !NativeInputs.moving || !NativeInputs.available() || tex.getTextureFormat()!=TextureFormat.RGBA8
                || tex.getWidth()>4096 || tex.getHeight()>2160) return tex.handle();
        if (current==null) {
            var state=new GeneratedDetail(ctx,tex.getWidth(),tex.getHeight());
            try {
                state.create(ctx);
                current=state;
                LOG.log(System.Logger.Level.INFO,"[HaihouFrame] Generated detail "+state.width+"x"+state.height);
            } catch (IOException | RuntimeException e) {
                state.destroy();
                failed=true;
                LOG.log(System.Logger.Level.WARNING,"Generated detail unavailable, retaining provider image",e);
                return tex.handle();
            }
        }
        // Resize is allowed to fall back until the swapchain has drained.
        if (current.device!=ctx.getVkDevice() || current.width!=tex.getWidth() || current.height!=tex.getHeight())
            return tex.handle();
        current.record(cmd,tex.handle());
        return current.images[1];
    }

    // Called on destruction only after the presenter has joined and queues are idle.
    public static void release() {
        if (current!=null) current.destroy();
        current=null;
        failed=false;
    }

    private static void check(int result) {
        if (result!=VK_SUCCESS) throw new IllegalStateException("Vulkan detail resource creation "+result);
    }

    private void create(VulkanDevice context) throws IOException {
        try (MemoryStack stack=MemoryStack.stackPush();
             var stream=GeneratedDetail.class.getResourceAsStream("/haihou_detail.spv")) {
            if (stream==null) throw new IOException("Missing detail shader");
            var physical=context.getPhysicalDevice();
            var count=stack.ints(0);
            vkGetPhysicalDeviceQueueFamilyProperties(physical,count,null);
            var props=VkQueueFamilyProperties.calloc(count.get(0),stack);
            vkGetPhysicalDeviceQueueFamilyProperties(physical,count,props);
            var queue=context.getDedicatedPresentQueue();
            if ((props.get(context.getMainQueue().getQueueFamilyIndex()).queueFlags()&VK_QUEUE_COMPUTE_BIT)==0
                    || queue!=null && (props.get(queue.getQueueFamilyIndex()).queueFlags()&VK_QUEUE_COMPUTE_BIT)==0)
                throw new IOException("Present queue cannot run compute");
            var formats=VkFormatProperties.calloc(stack);
            vkGetPhysicalDeviceFormatProperties(physical,VK_FORMAT_R8G8B8A8_UNORM,formats);
            if ((formats.optimalTilingFeatures()&VK_FORMAT_FEATURE_STORAGE_IMAGE_BIT)==0)
                throw new IOException("No RGBA8 storage");
            LongBuffer ptr=stack.mallocLong(1);
            var mem=VkPhysicalDeviceMemoryProperties.calloc(stack);
            vkGetPhysicalDeviceMemoryProperties(physical,mem);
            var bindings=VkDescriptorSetLayoutBinding.calloc(2,stack);
            for (int i=0;i<2;i++) {
                var desc=VkImageCreateInfo.calloc(stack).sType$Default().imageType(VK_IMAGE_TYPE_2D)
                        .format(VK_FORMAT_R8G8B8A8_UNORM).mipLevels(1).arrayLayers(1).samples(VK_SAMPLE_COUNT_1_BIT)
                        .tiling(VK_IMAGE_TILING_OPTIMAL).sharingMode(VK_SHARING_MODE_EXCLUSIVE)
                        .usage(VK_IMAGE_USAGE_STORAGE_BIT|(i==0?VK_IMAGE_USAGE_TRANSFER_DST_BIT:VK_IMAGE_USAGE_TRANSFER_SRC_BIT));
                desc.extent().set(width,height,1);
                check(vkCreateImage(device,desc,null,ptr));
                images[i]=ptr.get(0);
                var req=VkMemoryRequirements.calloc(stack);
                vkGetImageMemoryRequirements(device,images[i],req);
                int type=0;
                while (type<mem.memoryTypeCount() && ((req.memoryTypeBits() & (1<<type))==0 ||
                        (mem.memoryTypes(type).propertyFlags() & VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT)==0)) type++;
                if (type>=mem.memoryTypeCount()) throw new IOException("No local image memory");
                check(vkAllocateMemory(device,VkMemoryAllocateInfo.calloc(stack).sType$Default()
                        .allocationSize(req.size()).memoryTypeIndex(type),null,ptr));
                memory[i]=ptr.get(0);
                check(vkBindImageMemory(device,images[i],memory[i],0));
                var view=VkImageViewCreateInfo.calloc(stack).sType$Default().image(images[i])
                        .viewType(VK_IMAGE_VIEW_TYPE_2D).format(VK_FORMAT_R8G8B8A8_UNORM);
                view.subresourceRange().set(VK_IMAGE_ASPECT_COLOR_BIT,0,1,0,1);
                check(vkCreateImageView(device,view,null,ptr));
                views[i]=ptr.get(0);
                bindings.get(i).binding(i).descriptorCount(1).descriptorType(VK_DESCRIPTOR_TYPE_STORAGE_IMAGE)
                        .stageFlags(VK_SHADER_STAGE_COMPUTE_BIT);
            }
            check(vkCreateDescriptorSetLayout(device,VkDescriptorSetLayoutCreateInfo.calloc(stack).sType$Default()
                    .pBindings(bindings),null,ptr));
            descriptors=ptr.get(0);
            var sizes=VkDescriptorPoolSize.calloc(1,stack).type(VK_DESCRIPTOR_TYPE_STORAGE_IMAGE).descriptorCount(2);
            check(vkCreateDescriptorPool(device,VkDescriptorPoolCreateInfo.calloc(stack).sType$Default()
                    .maxSets(1).pPoolSizes(sizes),null,ptr));
            pool=ptr.get(0);
            check(vkAllocateDescriptorSets(device,VkDescriptorSetAllocateInfo.calloc(stack).sType$Default()
                    .descriptorPool(pool).pSetLayouts(stack.longs(descriptors)),ptr));
            set=ptr.get(0);
            var writes=VkWriteDescriptorSet.calloc(2,stack);
            for(int i=0;i<2;i++) {
                var info=VkDescriptorImageInfo.calloc(1,stack).imageView(views[i]).imageLayout(VK_IMAGE_LAYOUT_GENERAL);
                writes.get(i).sType$Default().dstSet(set).dstBinding(i).descriptorCount(1)
                        .descriptorType(VK_DESCRIPTOR_TYPE_STORAGE_IMAGE).pImageInfo(info);
            }
            vkUpdateDescriptorSets(device,writes,null);
            check(vkCreatePipelineLayout(device,VkPipelineLayoutCreateInfo.calloc(stack).sType$Default()
                    .pSetLayouts(stack.longs(descriptors)),null,ptr));
            layout=ptr.get(0);
            var bytes=stream.readAllBytes();
            check(vkCreateShaderModule(device,VkShaderModuleCreateInfo.calloc(stack).sType$Default()
                    .pCode(stack.malloc(bytes.length).put(bytes).flip()),null,ptr));
            long shader=ptr.get(0);
            try {
                var c=VkComputePipelineCreateInfo.calloc(1,stack).sType$Default().layout(layout);
                c.stage().sType$Default().stage(VK_SHADER_STAGE_COMPUTE_BIT).module(shader).pName(stack.UTF8("main"));
                check(vkCreateComputePipelines(device,0,c,null,ptr));
                pipeline=ptr.get(0);
            } finally { vkDestroyShaderModule(device,shader,null); }
        }
    }

    private static void transition(VkImageMemoryBarrier b,long image,int from,int to,int src,int dst) {
        b.sType$Default().srcAccessMask(src).dstAccessMask(dst).oldLayout(from).newLayout(to)
                .srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED).dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED).image(image);
        b.subresourceRange().set(VK_IMAGE_ASPECT_COLOR_BIT,0,1,0,1);
    }

    private void record(VkCommandBuffer cmd,long source) {
        try (MemoryStack stack=MemoryStack.stackPush()) {
            var b=VkImageMemoryBarrier.calloc(2,stack);
            // All uses of both scratch images are ordered on presentationWorkQueue.
            // Discard old pixels only after earlier reads in both stages have finished.
            int stages=VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT|VK_PIPELINE_STAGE_TRANSFER_BIT;
            transition(b.get(0),images[0],VK_IMAGE_LAYOUT_UNDEFINED,VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,0,VK_ACCESS_TRANSFER_WRITE_BIT);
            transition(b.get(1),images[1],VK_IMAGE_LAYOUT_UNDEFINED,VK_IMAGE_LAYOUT_GENERAL,0,VK_ACCESS_SHADER_WRITE_BIT);
            vkCmdPipelineBarrier(cmd,stages,stages,0,null,null,b);
            var copy=VkImageCopy.calloc(1,stack);
            copy.srcSubresource().set(VK_IMAGE_ASPECT_COLOR_BIT,0,0,1);
            copy.dstSubresource().set(VK_IMAGE_ASPECT_COLOR_BIT,0,0,1);
            copy.extent().set(width,height,1);
            vkCmdCopyImage(cmd,source,VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,images[0],VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,copy);
            b.limit(1);
            transition(b.get(0),images[0],VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,VK_IMAGE_LAYOUT_GENERAL,
                    VK_ACCESS_TRANSFER_WRITE_BIT,VK_ACCESS_SHADER_READ_BIT);
            vkCmdPipelineBarrier(cmd,VK_PIPELINE_STAGE_TRANSFER_BIT,VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,0,null,null,b);
            vkCmdBindPipeline(cmd,VK_PIPELINE_BIND_POINT_COMPUTE,pipeline);
            vkCmdBindDescriptorSets(cmd,VK_PIPELINE_BIND_POINT_COMPUTE,layout,0,stack.longs(set),null);
            vkCmdDispatch(cmd,(width+15)/16,(height+15)/16,1);
            transition(b.get(0),images[1],VK_IMAGE_LAYOUT_GENERAL,VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                    VK_ACCESS_SHADER_WRITE_BIT,VK_ACCESS_TRANSFER_READ_BIT);
            vkCmdPipelineBarrier(cmd,VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,VK_PIPELINE_STAGE_TRANSFER_BIT,0,null,null,b);
        }
    }

    private void destroy() {
        if (pipeline!=0) vkDestroyPipeline(device,pipeline,null);
        if (layout!=0) vkDestroyPipelineLayout(device,layout,null);
        if (pool!=0) vkDestroyDescriptorPool(device,pool,null);
        if (descriptors!=0) vkDestroyDescriptorSetLayout(device,descriptors,null);
        for (int i=0;i<2;i++) {
            if (views[i]!=0) vkDestroyImageView(device,views[i],null);
            if (images[i]!=0) vkDestroyImage(device,images[i],null);
            if (memory[i]!=0) vkFreeMemory(device,memory[i],null);
        }
    }
}
