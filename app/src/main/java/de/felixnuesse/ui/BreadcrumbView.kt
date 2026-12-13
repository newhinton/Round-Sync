package de.felixnuesse.ui

import android.content.Context
import android.content.res.Resources.NotFoundException
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import ca.pkay.rcloneexplorer.databinding.CustomuiBreadcrumbviewBinding

class BreadcrumbView : HorizontalScrollView {


    private lateinit var crumbHolder: LinearLayout
    private var crumbStack = java.util.ArrayDeque(listOf<CrumbView>())
    private var onClickListener: OnClickListener? = null

    private var binding = CustomuiBreadcrumbviewBinding.inflate(LayoutInflater.from(context), this, true)

    private lateinit var mContext: Context

    interface OnClickListener {
        fun onBreadCrumbClicked(path: String?)
    }


    constructor(context: Context, attrs: AttributeSet, defStyle: Int) : super(context, attrs, defStyle)  {
        init(context)
    }
    constructor(context: Context, attrs: AttributeSet) : super(context, attrs)  {
        init(context)
    }
    constructor(context: Context) : super(context)  {
        init(context)
    }

    private fun init(context: Context) {
        mContext = context
        crumbHolder = binding.crumbHolder
        crumbHolder.removeAllViews()
    }

    fun setOnClickListener(listener: OnClickListener?) {
        onClickListener = listener
    }

    fun hideFor(listener: OnClickListener) {
        if (onClickListener !== listener) return
        onClickListener = null
        clearCrumbs()
        visibility = GONE
    }

    fun buildBreadCrumbsFromPath(path: String) {
        var index = if (path.startsWith("/")) 1 else 0
        while (path.indexOf("/", index).also { index = it } > 0) {
            val fullPath = path.substring(0, index)
            val i = fullPath.lastIndexOf("/")
            val displayPath = if (i >= 0 && i + 1 < fullPath.length) {
                fullPath.substring(i + 1)
            } else {
                fullPath
            }
            addCrumb(displayPath, fullPath)
            index++
        }
        val i = path.lastIndexOf("/")
        if (i >= 0 && i + 1 < path.length) {
            val displayName = path.substring(i + 1)
            addCrumb(displayName, path)
        } else {
            addCrumb(path, path)
        }
    }

    fun clearCrumbs() {
        crumbHolder.removeAllViews()
        crumbStack.clear()
    }

    fun addCrumb(crumbTitle: String, path: String) {
        // Inflate with this view's (activity-themed) context: the crumb layout resolves
        // theme attributes such as ?attr/colorOnPrimaryContainer, which the application
        // context's default theme cannot provide.
        val crumb = CrumbView(context)
        crumb.setTitle(crumbTitle)
        crumb.setPath(path)
        crumb.setActive(true)
        crumb.showArrow(false)

        if (crumbStack.size == 0) {
            crumb.showHome()
        }

        crumb.setOnClickListener {
            onClickListener?.onBreadCrumbClicked(path)
            removeCrumbsUpTo(path)
        }


        if (crumbStack.size >= 1) {
            val previousCrumb = crumbStack.last()
            previousCrumb.setActive(false)
            previousCrumb.showArrow(true)

        }

        crumbStack.add(crumb)
        crumbHolder.addView(crumb)
        crumbHolder.post { smoothScrollTo(crumb.left - 50, 0) }
    }

    fun removeCrumbsUpTo(path: String) {
        if(crumbStack.size >= 1) {
            try{
                var currentTop = crumbStack.lastOrNull()
                while (currentTop != null) {
                    if(currentTop.getPath() == path){
                        setLastCrumbSelected()
                        return
                    }
                    crumbHolder.removeView(currentTop)
                    crumbStack.removeLastOccurrence(currentTop)
                    currentTop = crumbStack.lastOrNull()
                }
            } catch (e: NotFoundException) {
                setLastCrumbSelected()
                return
            }
        }
    }

    fun removeLastCrumb() {
        if(crumbStack.size >= 1) {
            val crumb = crumbStack.removeLast()
            crumbHolder.removeView(crumb)
        }
        setLastCrumbSelected()
    }

    private fun setLastCrumbSelected() {
        if(crumbStack.size >= 1) {
            crumbStack.last().setActive(true)
            crumbStack.last().showArrow(false)

        }
    }
}
