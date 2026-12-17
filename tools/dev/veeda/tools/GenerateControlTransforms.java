package dev.veeda.tools;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Ports Create's client value-box geometry classes into the adapter's control package. */
public final class GenerateControlTransforms {
    static final List<String> NAMES = List.of(
            "ValueBoxTransform",
            "CenteredSideValueBoxTransform",
            "BasinValueBox",
            "FunnelFilterSlotPositioning",
            "SmartChuteFilterSlotPositioning",
            "DeployerFilterSlot",
            "SmartPipeFilterSlot",
            "FilteredDetectorFilterSlot",
            "ControlsSlot",
            "CrateSlot",
            "ObserverFilterSlot",
            "RollerValueBox",
            "HatchFilterSlot",
            "SawFilterSlot",
            "BrassTunnelFilterSlot",
            "MotorValueBox",
            "ControllerValueBoxTransform",
            "CartAssemblerValueBoxTransform",
            "BrassDiodeScrollSlot",
            "SelectionModeValueBox",
            "DirectionalExtenderScrollOptionSlot",
            "SteamEngineValueBox",
            "EjectorSlot",
            "ValveHandleValueBox",
            "BrassTunnelModeSlot");

    public static void main(String[] args) throws Exception {
        ToolInputs in = ToolInputs.of(args);
        Path client = in.createClient().resolve("java/com/zurrtum/create/client");
        Path dest = in.root.resolve("main/java/com/zurrtum/create/infrastructure/polymer/control");
        Pattern clientImport = Pattern.compile("(?m)^import com\\.zurrtum\\.create\\.client\\.[\\w.]+\\.(\\w+);\\s*$");
        for (String name : NAMES) {
            List<Path> matches;
            try (var walk = Files.walk(client)) {
                matches = walk.filter(p -> p.getFileName().toString().equals(name + ".java"))
                        .toList();
            }
            if (matches.size() != 1) throw new IllegalStateException(name + " " + matches);
            String source =
                    Files.readString(matches.get(0), StandardCharsets.UTF_8).replace("\r\n", "\n");
            source =
                    source.replaceFirst("package [^;]+;", "package com.zurrtum.create.infrastructure.polymer.control;");
            source = source.replace("import com.mojang.blaze3d.vertex.PoseStack;", "");
            source = source.replace("import com.zurrtum.create.client.flywheel.lib.transform.TransformStack;", "");
            source = source.replace(
                    "import com.zurrtum.create.client.foundation.blockEntity.behaviour.ValueBoxTransform;", "");
            source = source.replace("PoseStack", "ControlPose").replace("TransformStack.of(ms)", "ms");
            Matcher m = clientImport.matcher(source);
            StringBuilder out = new StringBuilder();
            while (m.find())
                m.appendReplacement(out, NAMES.contains(m.group(1)) ? "" : Matcher.quoteReplacement(m.group()));
            m.appendTail(out);
            source = out.toString();
            if (source.contains("com.zurrtum.create.client."))
                throw new IllegalStateException("Client dependency in " + name);
            ToolInputs.write(dest.resolve(name + ".java"), source);
        }
        System.out.println(
                "Generated " + NAMES.size() + " server-side value-box geometry classes; run spotlessApply next");
    }
}
