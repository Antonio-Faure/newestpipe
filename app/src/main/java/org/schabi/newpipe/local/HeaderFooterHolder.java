/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.local;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

/**
 * Holder for RecyclerView header and footer views.
 *
 * <p>The {@code itemView} is always a fresh, unattached {@link FrameLayout} container, so
 * {@link RecyclerView.Adapter#onCreateViewHolder(ViewGroup, int)} never returns a view that is
 * already attached to the RecyclerView. This avoids the crash
 * {@code IllegalStateException: ViewHolder views must not be attached when created} that happens
 * when the same header or footer view instance is requested again by the RecyclerView prefetcher
 * (e.g. while scrolling after deleting an item) while it is still attached.</p>
 *
 * <p>The actual header/footer view is only moved into this container when the container is
 * attached to the window, unless it is not attached anywhere yet. A view which is currently
 * visible in another holder is therefore not stolen by a detached prefetch holder.</p>
 */
public class HeaderFooterHolder extends RecyclerView.ViewHolder {
    @NonNull
    private final FrameLayout container;
    @Nullable
    private View contentView;

    public HeaderFooterHolder(@NonNull final Context context) {
        super(new FrameLayout(context));
        container = (FrameLayout) itemView;
        container.setLayoutParams(new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        container.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull final View v) {
                ensureContentAttached();
            }

            @Override
            public void onViewDetachedFromWindow(@NonNull final View v) {
                // Nothing to do
            }
        });
    }

    /**
     * Sets the header or footer view to display in this holder.
     *
     * @param view the header/footer view, or {@code null} to clear it
     */
    public void bind(@Nullable final View view) {
        contentView = view;
        ensureContentAttached();
    }

    private void ensureContentAttached() {
        final View view = contentView;
        if (view == null || view.getParent() == container) {
            return;
        }

        final ViewParent currentParent = view.getParent();
        final boolean containerAttached = container.isAttachedToWindow();
        if (!containerAttached && currentParent instanceof View
                && ((View) currentParent).isAttachedToWindow()) {
            // This holder is only being prefetched: keep the visible view in its current holder
            // and move it here later, when this container gets attached to the window.
            return;
        }

        if (currentParent instanceof ViewGroup) {
            ((ViewGroup) currentParent).removeView(view);
        }

        final FrameLayout.LayoutParams layoutParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            final ViewGroup.MarginLayoutParams margins =
                    (ViewGroup.MarginLayoutParams) view.getLayoutParams();
            layoutParams.setMargins(margins.leftMargin, margins.topMargin,
                    margins.rightMargin, margins.bottomMargin);
        }

        container.removeAllViews();
        container.addView(view, layoutParams);
    }
}
