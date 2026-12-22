package at.fhcampus.flowblocks.io;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Deletes a file or folder inside the working directory. Typical use: compensation (undo a write). */
public final class DeleteFileBlock implements Block {

    private static final BlockSpec SPEC = BlockSpec.of("file.delete", "delete {path}", "data",
            "Deletes a file or a folder (with its content) inside the working directory. Missing files are fine.",
            ParamSpec.text("path", true, null, "file or folder, relative to the working directory"))
            .withDoc("Deletes a file or folder. Mostly used as an undo step: if a later step fails, files written earlier are removed again (compensation).",
                    List.of("delete", "remove", "undo", "cleanup", "compensate", "file", "folder"),
                    "delete out/letters -> folder removed",
                    List.of());

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public boolean hasSideEffects() {
        return true;
    }

    @Override
    public void execute(StepContext ctx) throws IOException {
        Path base = ctx.resolvePath(".").toAbsolutePath().normalize();
        Path target = ctx.resolvePath(ctx.text("path")).toAbsolutePath().normalize();
        if (!target.startsWith(base) || target.equals(base)) {
            throw new IllegalArgumentException("refusing to delete '" + target + "': only paths inside the working directory");
        }
        if (!Files.exists(target)) {
            ctx.log("nothing to delete at " + ctx.text("path"));
            return;
        }
        try (Stream<Path> walk = Files.walk(target)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(p);
            }
        }
        ctx.log("deleted " + ctx.text("path"));
    }
}
