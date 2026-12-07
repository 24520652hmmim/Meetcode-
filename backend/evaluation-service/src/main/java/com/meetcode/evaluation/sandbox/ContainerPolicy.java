package com.meetcode.evaluation.sandbox;

import com.github.dockerjava.api.command.CreateContainerCmd;
import com.github.dockerjava.api.command.InspectContainerResponse;
import com.github.dockerjava.api.model.Capability;
import com.github.dockerjava.api.model.HostConfig;
import com.github.dockerjava.api.model.LogConfig;
import com.github.dockerjava.api.model.Ulimit;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;

final class ContainerPolicy {
    static final long MIB = 1L << 20;
    private static final String USER = "65532:65532";
    private static final String ENTRYPOINT = "/usr/local/bin/meetcode-runner";
    private static final List<String> SECURITY_OPTIONS = List.of("no-new-privileges=true", "apparmor=docker-default");
    private static final long PIDS = 64;
    private static final long CPU_PERIOD = 100_000;
    private static final List<Ulimit> ULIMITS = List.of(new Ulimit("nofile", 128, 128),
            new Ulimit("core", 0, 0), new Ulimit("fsize", 8 * MIB, 8 * MIB));

    private final long memory;
    private final Map<String, String> scratch;
    private final String[] args;

    ContainerPolicy(SandboxRuntime.Invocation invocation, boolean executableScratch) {
        memory = invocation.memoryMb() * MIB;
        scratch = Map.of("/work", "rw,nosuid,nodev," + (executableScratch ? "exec" : "noexec")
                + ",size=64m,mode=0700,uid=65532,gid=65532");
        args = new String[]{invocation.stage().name().toLowerCase(java.util.Locale.ROOT), Long.toString(memory)};
    }

    CreateContainerCmd configure(CreateContainerCmd command) {
        var host = HostConfig.newHostConfig().withPrivileged(false).withReadonlyRootfs(true)
                .withNetworkMode("none").withPidMode("").withIpcMode("none").withCgroupnsMode("private")
                .withCapDrop(Capability.ALL).withSecurityOpts(SECURITY_OPTIONS).withRuntime("runc")
                .withMemory(memory).withMemorySwap(memory).withOomKillDisable(false)
                .withCpuPeriod(CPU_PERIOD).withCpuQuota(CPU_PERIOD).withPidsLimit(PIDS)
                .withUlimits(ULIMITS).withTmpFs(scratch).withAutoRemove(false)
                .withLogConfig(new LogConfig(LogConfig.LoggingType.NONE));
        return command.withHostConfig(host).withUser(USER).withEntrypoint(ENTRYPOINT).withCmd(args)
                .withWorkingDir("/work").withTty(false).withNetworkDisabled(true)
                .withAttachStdin(true).withAttachStdout(true).withAttachStderr(true)
                .withStdinOpen(true).withStdInOnce(true);
    }

    boolean matches(InspectContainerResponse container, SandboxRuntime.Invocation invocation,
                    Map<String, String> labels) {
        var host = container.getHostConfig();
        var config = container.getConfig();
        if (host == null || config == null || config.getLabels() == null || host.getLogConfig() == null) return false;
        return invocation.image().equals(container.getImageId()) && config.getLabels().entrySet().containsAll(labels.entrySet())
                && USER.equals(config.getUser()) && "/work".equals(config.getWorkingDir())
                && Arrays.equals(config.getEntrypoint(), new String[]{ENTRYPOINT}) && Arrays.equals(args, config.getCmd())
                && Boolean.FALSE.equals(config.getTty()) && Boolean.TRUE.equals(config.getStdinOpen())
                && Boolean.TRUE.equals(config.getNetworkDisabled()) && empty(config.getVolumes())
                && empty(config.getExposedPorts()) && config.getHealthcheck() == null
                && Boolean.FALSE.equals(host.getPrivileged()) && Boolean.TRUE.equals(host.getReadonlyRootfs())
                && Boolean.FALSE.equals(host.getAutoRemove()) && !Boolean.TRUE.equals(host.getOomKillDisable())
                && "none".equals(host.getNetworkMode()) && "none".equals(host.getIpcMode())
                && "private".equals(host.getCgroupnsMode()) && "runc".equals(host.getRuntime())
                && emptyText(host.getPidMode()) && emptyText(host.getUtSMode()) && emptyText(host.getUsernsMode())
                && host.getBinds().length == 0 && host.getLinks().length == 0 && empty(host.getMounts())
                && empty(host.getVolumesFrom()) && empty(host.getDevices()) && empty(host.getDeviceRequests())
                && empty(host.getDeviceCgroupRules()) && empty(host.getGroupAdd()) && empty(host.getSysctls())
                && empty(host.getCapAdd()) && Arrays.equals(host.getCapDrop(), new Capability[]{Capability.ALL})
                && host.getSecurityOpts() != null && host.getSecurityOpts().size() == SECURITY_OPTIONS.size()
                && host.getSecurityOpts().containsAll(SECURITY_OPTIONS)
                && Objects.equals(host.getCpuPeriod(), CPU_PERIOD) && Objects.equals(host.getCpuQuota(), CPU_PERIOD)
                && Objects.equals(host.getMemory(), memory) && Objects.equals(host.getMemorySwap(), memory)
                && Objects.equals(host.getPidsLimit(), PIDS) && scratch.equals(host.getTmpFs())
                && host.getLogConfig().getType() == LogConfig.LoggingType.NONE && matchesLimits(host.getUlimits())
                && (container.getMounts() == null || container.getMounts().stream()
                    .allMatch(mount -> mount.getDestination() != null
                            && "/work".equals(mount.getDestination().getPath())
                            && emptyText(mount.getSource())));
    }

    private static boolean matchesLimits(Ulimit[] limits) {
        if (limits == null || limits.length != ULIMITS.size()) return false;
        return ULIMITS.stream().allMatch(limit -> Arrays.stream(limits).anyMatch(actual ->
                limit.getName().equals(actual.getName()) && limit.getSoftLong().equals(actual.getSoftLong())
                        && limit.getHardLong().equals(actual.getHardLong())));
    }

    private static boolean emptyText(String value) { return value == null || value.isEmpty(); }
    private static boolean empty(Object[] values) { return values == null || values.length == 0; }
    private static boolean empty(Collection<?> values) { return values == null || values.isEmpty(); }
    private static boolean empty(Map<?, ?> values) { return values == null || values.isEmpty(); }
}
