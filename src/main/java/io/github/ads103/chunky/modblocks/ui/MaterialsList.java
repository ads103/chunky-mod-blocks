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

import io.github.ads103.chunky.modblocks.ModMaterials;
import javafx.application.Platform;
import javafx.collections.ObservableList;
import javafx.collections.transformation.TransformationList;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.ListView;
import se.llbit.chunky.ui.render.RenderControlsTab;
import se.llbit.chunky.ui.render.tabs.MaterialsTab;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Adds the blocks of mods to the list in the Materials tab of Chunky. The tab makes the list when it is
 * created, before any block of a mod is known.
 */
final class MaterialsList {
  private final ObservableList<String> materials;
  private final AtomicBoolean updating = new AtomicBoolean();

  private MaterialsList(ObservableList<String> materials) {
    this.materials = materials;
  }

  /** @return The list, or null if the tab is not there or does not look as expected */
  static MaterialsList find(Collection<RenderControlsTab> tabs) {
    for (RenderControlsTab tab : tabs) {
      if (tab instanceof MaterialsTab) {
        ListView<String> view = findList(tab.getTabContent());
        if (view != null) {
          ObservableList<?> list = view.getItems();
          while (list instanceof TransformationList) {
            // The view shows a filtered and sorted version of the list.
            list = ((TransformationList<?, ?>) list).getSource();
          }
          @SuppressWarnings("unchecked")
          ObservableList<String> materials = (ObservableList<String>) list;
          return new MaterialsList(materials);
        }
      }
    }
    return null;
  }

  @SuppressWarnings("unchecked")
  private static ListView<String> findList(Node node) {
    if (node instanceof ListView) {
      return (ListView<String>) node;
    }
    if (node instanceof Parent) {
      for (Node child : ((Parent) node).getChildrenUnmodifiable()) {
        ListView<String> list = findList(child);
        if (list != null) {
          return list;
        }
      }
    }
    return null;
  }

  /** Add the blocks of every scene that is loaded from now on. */
  void listen() {
    ModMaterials.onNewName(() -> {
      // There can be thousands of new names, so all that are there when the user interface has time are added at once.
      if (updating.compareAndSet(false, true)) {
        Platform.runLater(() -> {
          updating.set(false);
          update();
        });
      }
    });
    update();
  }

  /** Add the blocks that were found since the last time. */
  private void update() {
    Set<String> known = new HashSet<>(materials);
    List<String> missing = new ArrayList<>();
    for (String name : ModMaterials.names()) {
      if (!known.contains(name)) {
        missing.add(name);
      }
    }
    if (!missing.isEmpty()) {
      materials.addAll(missing);
    }
  }
}
