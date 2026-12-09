// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.viewer;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.function.Consumer;
import java.util.stream.Stream;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.jspecify.annotations.Nullable;

/**
 * Looks up and drives live JavaFX controls on the application thread.
 */
final class ViewerDesktopControls {
    private ViewerDesktopControls() {
    }

    static void openDialog(
        final Node root,
        final String button,
        final String title,
        final ButtonType result,
        final Consumer<DialogPane> inspect
    ) {
        final Button launcher = (
            components(root).filter(Button.class::isInstance).map(Button.class::cast)
            .filter(candidate -> button.equals(candidate.getText())).findFirst().orElseThrow()
        );
        final FutureTask<@Nullable Void> interaction = new FutureTask<>(() -> {
            final DialogPane dialog = component(window(title).getScene().getRoot(), DialogPane.class);
            try {
                inspect.accept(dialog);
            } finally {
                ((Button) dialog.lookupButton(result)).fire();
            }
            return null;
        });
        Platform.runLater(interaction);
        launcher.fire();
        assertTrue(interaction.isDone(), "the visible dialog was exercised");
        try {
            interaction.get();
        } catch (final InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        } catch (final ExecutionException failed) {
            throw new AssertionError(failed);
        }
    }

    static Node labelled(final DialogPane dialog, final String label) {
        return (
            components(dialog).filter(Label.class::isInstance).map(Label.class::cast)
            .filter(caption -> label.equals(caption.getText()))
            .findFirst().orElseThrow().getLabelFor()
        );
    }

    static Stage window(final String title) {
        return (
            Window.getWindows().stream().filter(Stage.class::isInstance).map(Stage.class::cast)
            .filter(stage -> stage.isShowing() && stage.getTitle().startsWith(title))
            .findFirst().orElseThrow()
        );
    }

    static <T extends Node> T component(final Node owner, final Class<T> type) {
        return components(owner).filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }

    static Stream<Node> components(final Node node) {
        if (node instanceof Parent parent) {
            return Stream.concat(
                Stream.of(node),
                parent.getChildrenUnmodifiable().stream().flatMap(ViewerDesktopControls::components)
            );
        }
        return Stream.of(node);
    }

    /**
     * Closes an expected second modal dialog while the form action that opened it is still running.
     */
    static final class FollowupDialog implements AutoCloseable {
        private final FutureTask<Boolean> interaction;

        FollowupDialog(final String title) {
            interaction = new FutureTask<>(() -> {
                final DialogPane pane = component(window(title).getScene().getRoot(), DialogPane.class);
                ((Button) pane.lookupButton(ButtonType.OK)).fire();
                return true;
            });
        }

        void expect() {
            Platform.runLater(interaction);
        }

        @Override
        public void close() {
            assertTrue(interaction.isDone(), "the expected follow-up dialog opened");
            try {
                assertTrue(interaction.get(), "the follow-up dialog was acknowledged");
            } catch (final InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new AssertionError(interrupted);
            } catch (final ExecutionException failed) {
                throw new AssertionError(failed);
            }
        }
    }

}
