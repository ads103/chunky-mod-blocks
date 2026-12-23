/*
 * Copyright (c) 2026 Chunky contributors
 *
 * This file is part of Chunky.
 *
 * Chunky is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Chunky is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 * You should have received a copy of the GNU General Public License
 * along with Chunky.  If not, see <http://www.gnu.org/licenses/>.
 */
package io.github.ads103.chunky.modblocks.ui;

import io.github.ads103.chunky.modblocks.ModAssets;
import io.github.ads103.chunky.modblocks.ModBlocksConfig;
import io.github.ads103.chunky.modblocks.ModContext;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TextArea;
import javafx.scene.control.TitledPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import se.llbit.chunky.main.Chunky;
import se.llbit.chunky.renderer.scene.Scene;
import se.llbit.chunky.ui.render.RenderControlsTab;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * The "Mod blocks" tab of the render controls: where the mods are, and what could not be drawn.
 *
 * <p>The settings are saved with the scene. Changing them takes effect the next time chunks are
 * loaded, because that is when the blocks of the world are looked up.
 */
public class ModBlocksTab implements RenderControlsTab {
  private static final int MAX_LISTED = 200;

  private final Chunky chunky;
  private final ModContext context;
  private final MaterialsList materials;

  private final ScrollPane root = new ScrollPane();
  private final CheckBox autoDetect = new CheckBox("Find the mods next to the world");
  private final Label detected = new Label();
  private final ListView<String> paths = new ListView<>();
  private final CheckBox light = new CheckBox("Blocks give off as much light as in the world");
  private final Label origin = new Label();
  private final Label status = new Label();
  private final Label saved = new Label();
  private final TextArea problems = new TextArea();
  private final TitledPane problemsPane = new TitledPane();

  private final AtomicInteger statusRequest = new AtomicInteger();
  private Scene scene;
  private boolean updating = false;
  private File lastDirectory = null;

  /** @param materials The list of the Materials tab, may be null */
  ModBlocksTab(Chunky chunky, ModContext context, MaterialsList materials) {
    this.chunky = chunky;
    this.context = context;
    this.materials = materials;

    Label title = new Label("Mod blocks");
    title.setStyle("-fx-font-weight: bold;");
    Label explanation = wrapped("Blocks from mods are drawn with the block states, models and "
      + "textures in the mod jars. Without the mods, they show up as purple unknown blocks.");

    autoDetect.setOnAction(e -> commit());
    detected.setWrapText(true);
    detected.setStyle("-fx-opacity: 0.8;");

    Label pathsLabel = new Label("More mods (jars, or folders that contain jars):");
    paths.setPrefHeight(110);
    paths.setMinHeight(70);
    paths.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
    paths.setPlaceholder(new Label("None"));

    Button addFolder = new Button("Add folder…");
    addFolder.setOnAction(e -> addFolder());
    Button addJars = new Button("Add jars…");
    addJars.setOnAction(e -> addJars());
    Button remove = new Button("Remove");
    remove.disableProperty().bind(paths.getSelectionModel().selectedItemProperty().isNull());
    remove.setOnAction(e -> removeSelected());
    HBox pathButtons = new HBox(8, addFolder, addJars, remove);

    light.setOnAction(e -> commit());

    origin.setWrapText(true);
    Button saveDefault = new Button("Use these settings for new scenes");
    saveDefault.setOnAction(e -> saveDefault());
    saved.setStyle("-fx-opacity: 0.8;");
    HBox defaultRow = new HBox(8, saveDefault, saved);

    status.setWrapText(true);
    Button reload = new Button("Reload chunks");
    reload.setOnAction(e -> reloadChunks());
    Label reloadHint = wrapped("Changes are used when chunks are loaded. Reload the chunks of the "
      + "scene to see them.");

    problems.setEditable(false);
    problems.setWrapText(true);
    problems.setPrefRowCount(8);
    problemsPane.setText("Blocks that are not drawn exactly");
    problemsPane.setContent(problems);
    problemsPane.setExpanded(false);

    VBox box = new VBox(8, title, explanation, autoDetect, detected, pathsLabel, paths,
      pathButtons, light, origin, defaultRow, status, new HBox(8, reload), reloadHint, problemsPane);
    box.setPadding(new Insets(10));
    HBox.setHgrow(paths, Priority.ALWAYS);

    root.setContent(box);
    root.setFitToWidth(true);
    // The list of render controls gives a tab the width that its content asks for. A label that wraps
    // asks for the width of its text on one line, so without a width here the text is cut off.
    root.setPrefWidth(420);
  }

  private static Label wrapped(String text) {
    Label label = new Label(text);
    label.setWrapText(true);
    return label;
  }

  @Override
  public void update(Scene scene) {
    this.scene = scene;
    refresh();
  }

  @Override
  public String getTabTitle() {
    return "Mod blocks";
  }

  @Override
  public Node getTabContent() {
    return root;
  }

  @Override
  public void onChunksLoaded() {
    Platform.runLater(this::refreshBlocks);
  }

  /** Show what is known since the blocks of the scene were loaded. */
  private void refreshBlocks() {
    refreshProblems();
    if (materials != null) {
      materials.update();
    }
  }

  /** Show the settings that apply to the scene. */
  private void refresh() {
    if (scene == null) {
      return;
    }
    ModContext.Effective effective = context.preview(scene);
    updating = true;
    try {
      autoDetect.setSelected(effective.config.autoDetect());
      paths.getItems().setAll(effective.config.paths());
      light.setSelected(effective.config.light());
    } finally {
      updating = false;
    }
    origin.setText("These settings are " + effective.origin.description + ".");

    if (!effective.config.autoDetect()) {
      detected.setText("");
    } else if (effective.worldDirectory == null) {
      detected.setText("No world is loaded yet.");
    } else if (effective.detected.isEmpty()) {
      detected.setText("Nothing found for the world " + effective.worldDirectory.getName()
        + ". It has to be in a saves folder next to a mods folder, or add the mods below.");
    } else {
      detected.setText("Found: " + effective.detected.stream().map(File::getPath)
        .collect(Collectors.joining(", ")));
    }
    refreshStatus();
    refreshBlocks();
  }

  /** Work out how many mods are used. Reading the jars takes a moment, so that is not done here. */
  private void refreshStatus() {
    int request = statusRequest.incrementAndGet();
    status.setText("Looking for mods…");
    Thread thread = new Thread(() -> {
      String text;
      try {
        context.sync();
        int sources = ModAssets.sourceCount();
        int namespaces = ModAssets.namespaces().size();
        text = sources == 0
          ? "No mods found."
          : "Using " + sources + " mod file" + (sources == 1 ? "" : "s") + " with assets for "
            + namespaces + " mod id" + (namespaces == 1 ? "" : "s") + ".";
      } catch (RuntimeException e) {
        text = "Could not read the mods: " + e.getMessage();
      }
      String result = text;
      Platform.runLater(() -> {
        if (request == statusRequest.get()) {
          status.setText(result);
        }
      });
    }, "ModBlocks-status");
    thread.setDaemon(true);
    thread.start();
  }

  private void refreshProblems() {
    Set<String> unknown = context.unknownNamespaces();
    Set<String> cubes = context.approximatedBlocks();
    StringBuilder text = new StringBuilder();
    if (!unknown.isEmpty()) {
      text.append("Not found in any mod (drawn as unknown blocks):\n");
      appendLimited(text, unknown);
      text.append('\n');
    }
    if (!cubes.isEmpty()) {
      text.append("Drawn as a cube because the model is made by the mod's code or uses a "
        + "feature that is not supported:\n");
      appendLimited(text, cubes);
    }
    if (text.length() == 0) {
      text.append("Nothing so far. This list fills in while chunks load.");
      problemsPane.setText("Blocks that are not drawn exactly");
    } else {
      problemsPane.setText("Blocks that are not drawn exactly (" + (unknown.size() + cubes.size())
        + ")");
    }
    problems.setText(text.toString());
  }

  private static void appendLimited(StringBuilder text, Set<String> names) {
    int shown = 0;
    for (String name : names) {
      if (shown++ >= MAX_LISTED) {
        text.append("  … and ").append(names.size() - MAX_LISTED).append(" more\n");
        break;
      }
      text.append("  ").append(name).append('\n');
    }
  }

  /** Save what the controls show to the scene. */
  private void commit() {
    if (updating || scene == null) {
      return;
    }
    context.saveToScene(scene, currentConfig());
    saved.setText("");
    refresh();
  }

  private ModBlocksConfig currentConfig() {
    return new ModBlocksConfig(autoDetect.isSelected(), new ArrayList<>(paths.getItems()),
      light.isSelected());
  }

  private void addFolder() {
    DirectoryChooser chooser = new DirectoryChooser();
    chooser.setTitle("Select a folder with mods");
    if (lastDirectory != null && lastDirectory.isDirectory()) {
      chooser.setInitialDirectory(lastDirectory);
    }
    File folder = chooser.showDialog(window());
    if (folder != null) {
      lastDirectory = folder.getParentFile();
      add(List.of(folder));
    }
  }

  private void addJars() {
    FileChooser chooser = new FileChooser();
    chooser.setTitle("Select mod jars");
    chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Mods", "*.jar", "*.zip"));
    if (lastDirectory != null && lastDirectory.isDirectory()) {
      chooser.setInitialDirectory(lastDirectory);
    }
    List<File> files = chooser.showOpenMultipleDialog(window());
    if (files != null && !files.isEmpty()) {
      lastDirectory = files.get(0).getParentFile();
      add(files);
    }
  }

  private void add(List<File> files) {
    List<String> items = new ArrayList<>(paths.getItems());
    for (File file : files) {
      String path = file.getAbsolutePath();
      if (!items.contains(path)) {
        items.add(path);
      }
    }
    paths.getItems().setAll(items);
    commit();
  }

  private void removeSelected() {
    List<String> items = new ArrayList<>(paths.getItems());
    items.removeAll(new ArrayList<>(paths.getSelectionModel().getSelectedItems()));
    paths.getItems().setAll(items);
    commit();
  }

  private void saveDefault() {
    context.saveAsDefault(currentConfig());
    saved.setText("Saved.");
  }

  private void reloadChunks() {
    if (scene == null) {
      return;
    }
    // Make sure the loading uses the settings that are shown, even if the scene was not saved.
    context.saveToScene(scene, currentConfig());
    chunky.getSceneManager().reloadChunks();
  }

  private Window window() {
    return root.getScene() == null ? null : root.getScene().getWindow();
  }
}
