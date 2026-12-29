package net.vheerden.archi.mcp.model;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.archimatetool.editor.model.IArchiveManager;
import com.archimatetool.editor.model.IEditorModelManager;
import com.archimatetool.editor.model.ModelChecker;
import com.archimatetool.model.IArchimateModel;

/**
 * What opening and saving a model needs from Archi. One small interface, so that a test can make Archi's own
 * save fail part-way, which a real one does only on a full disk.
 */
interface ArchiModels {

    List<IArchimateModel> open();

    boolean isDirty(IArchimateModel model);

    /** Opens a model in Archi, as its own "new model" does. */
    void register(IArchimateModel model);

    /** Archi's own save, on the UI thread. It opens a dialog when a check fails or the model has no file. */
    boolean save(IArchimateModel model) throws IOException;

    /** What Archi's integrity check, which its save repeats, finds wrong; empty when nothing is. */
    List<String> problems(IArchimateModel model);

    /** The image paths Archi holds in memory for the model. */
    Set<String> loadedImages(IArchimateModel model);

    /** The image paths the model's views use. */
    Set<String> usedImages(IArchimateModel model);

    static ArchiModels of(IEditorModelManager manager) {
        return new ArchiModels() {
            @Override
            public List<IArchimateModel> open() {
                return List.copyOf(manager.getModels());
            }

            @Override
            public boolean isDirty(IArchimateModel model) {
                return manager.isModelDirty(model);
            }

            @Override
            public void register(IArchimateModel model) {
                manager.registerModel(model);
            }

            @Override
            public boolean save(IArchimateModel model) throws IOException {
                return manager.saveModel(model);
            }

            @Override
            public List<String> problems(IArchimateModel model) {
                ModelChecker checker = new ModelChecker(model);
                return checker.checkAll() ? List.of() : List.copyOf(checker.getErrorMessages());
            }

            @Override
            public Set<String> loadedImages(IArchimateModel model) {
                return new HashSet<>(images(model).getLoadedImagePaths());
            }

            @Override
            public Set<String> usedImages(IArchimateModel model) {
                return images(model).getImagePaths();
            }

            private IArchiveManager images(IArchimateModel model) {
                return (IArchiveManager) model.getAdapter(IArchiveManager.class);
            }
        };
    }
}
