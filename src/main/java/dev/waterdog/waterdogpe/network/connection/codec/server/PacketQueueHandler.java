package dev.waterdog.waterdogpe.network.connection.codec.server;

import dev.waterdog.waterdogpe.network.NetworkMetrics;
import dev.waterdog.waterdogpe.network.connection.codec.batch.BatchFlags;
import dev.waterdog.waterdogpe.network.connection.peer.BedrockServerSession;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import io.netty.util.internal.PlatformDependent;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import lombok.extern.log4j.Log4j2;
import org.cloudburstmc.protocol.bedrock.netty.BedrockBatchWrapper;
import org.cloudburstmc.protocol.bedrock.netty.BedrockPacketWrapper;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.data.AttributeData;
import org.cloudburstmc.protocol.bedrock.data.entity.EntityDataMap;
import org.cloudburstmc.protocol.bedrock.packet.LevelEventPacket;
import org.cloudburstmc.protocol.bedrock.packet.SetEntityDataPacket;
import org.cloudburstmc.protocol.bedrock.packet.UpdateAttributesPacket;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Queue;

@Log4j2
public class PacketQueueHandler extends ChannelDuplexHandler {
    public static final String NAME = "packet-queue-handler";
    private static final int MAX_BATCHES = 256;
    private static final int MAX_PACKETS = 8000;

    /**
     * Share of MAX_PACKETS at which the queue contents are reported once. An overrun kicks the player, so a
     * near miss is the only chance to see what a transfer buffers without costing a session.
     */
    private static final int HIGH_WATER_PERCENT = 50;

    /**
     * Number of packet types named in a queue report. Enough to tell a chunk stream apart from an entity or
     * metadata storm without flooding the log.
     */
    private static final int REPORTED_TYPES = 12;

    private final BedrockServerSession session;

    private int packetCounter = 0;
    private long byteCounter = 0;
    private boolean highWaterReported;

    private final Object2IntOpenHashMap<String> typeCounts = new Object2IntOpenHashMap<>();

    private final Queue<BedrockBatchWrapper> queue = PlatformDependent.newMpscQueue(MAX_BATCHES);

    private volatile boolean finished;
    private volatile boolean dropQueued;

    public PacketQueueHandler(BedrockServerSession session) {
        this.session = session;
    }

    /**
     * Drop queued batches instead of flushing them on removal.
     * Used when the transfer fails and the queue holds packets from the abandoned target server.
     */
    public void dropQueued() {
        this.dropQueued = true;
    }

    private void finish(ChannelHandlerContext ctx, boolean send) {
        if (this.finished) {
            return;
        }
        this.finished = true;

        if (ctx.pipeline().get(NAME) == this) {
            ctx.pipeline().remove(this);
        }

        BedrockBatchWrapper batch;
        while ((batch = this.queue.poll()) != null) {
            if (send) {
                ctx.write(batch);
            } else {
                batch.release();
            }
        }

        if (send) {
            ctx.flush();
        }
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        this.finish(ctx, false);
    }

    @Override
    public void handlerRemoved(ChannelHandlerContext ctx) {
        this.finish(ctx, !this.dropQueued && ctx.channel().isActive());
    }

    @Override
    public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) {
        if (this.finished || !(msg instanceof BedrockBatchWrapper batch) || batch.hasFlag(BatchFlags.SKIP_QUEUE)) {
            ctx.write(msg, promise);
            return;
        }

        if (this.queue.offer(batch) && this.packetCounter < MAX_PACKETS) {
            this.packetCounter += batch.getPackets().size();
            this.byteCounter += sizeOf(batch);
            this.recordTypes(batch);
            this.reportHighWater();
        } else {
            log.warn("[{}] has reached maximum transfer queue capacity: batches={} packets={} bytes={}", this.session.getSocketAddress(), this.queue.size(), this.packetCounter, this.byteCounter);
            log.warn("[{}] transfer queue contents: {}", this.session.getSocketAddress(), this.describeContents());
            this.finish(ctx, false);
            this.session.disconnect("Transfer queue got too large");

            NetworkMetrics metrics = ctx.channel().attr(NetworkMetrics.ATTRIBUTE).get();
            if (metrics != null) {
                metrics.packetQueueTooLarge();
            }
        }
    }

    private void reportHighWater() {
        if (this.highWaterReported || this.packetCounter * 100L < MAX_PACKETS * (long) HIGH_WATER_PERCENT) {
            return;
        }
        this.highWaterReported = true;
        log.warn("[{}] transfer queue passed {}% of capacity: batches={} packets={} bytes={}; contents: {}",
                this.session.getSocketAddress(), HIGH_WATER_PERCENT, this.queue.size(), this.packetCounter,
                this.byteCounter, this.describeContents());
    }

    private static long sizeOf(BedrockBatchWrapper batch) {
        if (batch.getCompressed() != null) {
            return batch.getCompressed().readableBytes();
        }
        if (batch.getUncompressed() != null) {
            return batch.getUncompressed().readableBytes();
        }
        long size = 0;
        for (BedrockPacketWrapper packet : batch.getPackets()) {
            if (packet.getPacketBuffer() != null) {
                size += packet.getPacketBuffer().readableBytes();
            }
        }
        return size;
    }

    private void recordTypes(BedrockBatchWrapper batch) {
        for (BedrockPacketWrapper packet : batch.getPackets()) {
            this.typeCounts.addTo(label(packet), 1);
        }
    }

    /**
     * Names one queued packet. The numeric id is always kept because unmapped packets all decode to the same
     * UnknownPacket class and would otherwise be indistinguishable from each other in the report. LevelEvent
     * carries every particle and sound under a single packet type, so it is broken down by event instead.
     */
    private static String label(BedrockPacketWrapper wrapper) {
        BedrockPacket packet = wrapper.getPacket();
        if (packet == null) {
            return "packetId(" + wrapper.getPacketId() + ")";
        }
        if (packet instanceof LevelEventPacket levelEvent) {
            return "LevelEventPacket:" + levelEvent.getType();
        }
        // The two heaviest entity packets say nothing about what is churning under one name either, so a
        // single-field update is named by the field it carries and anything wider only by how wide it is.
        if (packet instanceof SetEntityDataPacket setEntityData) {
            EntityDataMap metadata = setEntityData.getMetadata();
            if (metadata.size() != 1) {
                return "SetEntityDataPacket:fields=" + metadata.size();
            }
            return "SetEntityDataPacket:" + metadata.keySet().iterator().next();
        }
        if (packet instanceof UpdateAttributesPacket updateAttributes) {
            List<AttributeData> attributes = updateAttributes.getAttributes();
            if (attributes.size() != 1) {
                return "UpdateAttributesPacket:fields=" + attributes.size();
            }
            return "UpdateAttributesPacket:" + attributes.get(0).getName();
        }
        return packet.getClass().getSimpleName() + "(" + wrapper.getPacketId() + ")";
    }

    /**
     * Names the packet types that filled the queue. Without this an overrun only reports how many packets were
     * buffered, which is not enough to tell whether a downstream streams too much world on join or a transfer
     * simply stalled while ordinary traffic accumulated.
     */
    private String describeContents() {
        if (this.typeCounts.isEmpty()) {
            return "no decoded packets (batches passed through unparsed)";
        }

        List<Object2IntMap.Entry<String>> entries = new ArrayList<>(this.typeCounts.object2IntEntrySet());
        entries.sort(Comparator.comparingInt(Object2IntMap.Entry<String>::getIntValue).reversed());

        StringBuilder builder = new StringBuilder();
        int reported = 0;
        for (Object2IntMap.Entry<String> entry : entries) {
            if (reported == REPORTED_TYPES) {
                builder.append(", +").append(entries.size() - REPORTED_TYPES).append(" more types");
                break;
            }
            if (reported > 0) {
                builder.append(", ");
            }
            reported++;
            builder.append(entry.getKey()).append('=').append(entry.getIntValue());
        }
        return builder.toString();
    }
}
