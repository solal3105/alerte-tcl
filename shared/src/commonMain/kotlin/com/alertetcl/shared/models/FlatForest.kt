package com.alertetcl.shared.models

import kotlin.math.abs
import kotlin.math.exp

/**
 * Une forêt du modèle Vélo'v prête à calculer : tous ses arbres à la suite, dans les mêmes tableaux. Gardés un
 * par un, les 4 460 arbres du modèle faisaient plus de trente mille objets, que le ménage de la mémoire parcourt
 * sur iPhone pendant que l'interface attend ; rangés ainsi, moins de deux cents, et le calcul va plus vite.
 *
 * Refuse une forêt que [predict] ne saurait pas parcourir ([isWellFormed]).
 */
internal class FlatForest @Throws(IllegalArgumentException::class) constructor(forest: VelovForecastForest, variableCount: Int) {
    private val isProbability = forest.objective == "binary" || forest.objective == "cross_entropy"

    /** Premier nœud de chaque arbre. Comme pour un enfant, un rang négatif `e` désigne la feuille `leaves[~e]`. */
    private val roots = IntArray(forest.trees.size)
    private val features: IntArray
    private val thresholds: DoubleArray
    private val decisions: IntArray
    private val left: IntArray
    private val right: IntArray
    private val leaves: DoubleArray

    init {
        require(forest.trees.all { it.isWellFormed(variableCount) }) { "Arbre illisible" }
        val nodeCount = forest.trees.sumOf { it.features.size }
        features = IntArray(nodeCount)
        thresholds = DoubleArray(nodeCount)
        decisions = IntArray(nodeCount)
        left = IntArray(nodeCount)
        right = IntArray(nodeCount)
        leaves = DoubleArray(forest.trees.sumOf { it.leaves.size })

        var node = 0
        var leaf = 0
        forest.trees.forEachIndexed { rank, tree ->
            roots[rank] = placed(tree.root, node, leaf)
            tree.features.copyInto(features, node)
            tree.thresholds.copyInto(thresholds, node)
            tree.decisions.copyInto(decisions, node)
            for (own in tree.features.indices) {
                left[node + own] = placed(tree.left[own], node, leaf)
                right[node + own] = placed(tree.right[own], node, leaf)
            }
            tree.leaves.copyInto(leaves, leaf)
            node += tree.features.size
            leaf += tree.leaves.size
        }
    }

    /** La prédiction : la somme des feuilles atteintes dans chaque arbre, ramenée à une probabilité quand c'en est une. */
    fun predict(inputs: DoubleArray): Double {
        var sum = 0.0
        for (root in roots) sum += leafFrom(root, inputs)
        return if (isProbability) 1 / (1 + exp(-sum)) else sum
    }

    /** Parcours d'un arbre comme le fait LightGBM (`NumericalDecision`), valeurs manquantes comprises. */
    private fun leafFrom(root: Int, inputs: DoubleArray): Double {
        var node = root
        while (node >= 0) {
            var value = inputs[features[node]]
            val decision = decisions[node]
            val missing = (decision shr 2) and 3
            if (value.isNaN() && missing != MISSING_NAN) value = 0.0
            val goesLeft = if ((missing == MISSING_ZERO && abs(value) <= ZERO_THRESHOLD) || (missing == MISSING_NAN && value.isNaN())) {
                (decision and DEFAULT_LEFT_BIT) != 0
            } else {
                value <= thresholds[node]
            }
            node = if (goesLeft) left[node] else right[node]
        }
        return leaves[node.inv()]
    }

    private companion object {
        // decision_type de LightGBM
        const val CATEGORICAL_BIT = 1
        const val DEFAULT_LEFT_BIT = 2
        const val MISSING_ZERO = 1
        const val MISSING_NAN = 2
        const val ZERO_THRESHOLD = 1e-35

        /** Le rang [child], donné dans son arbre, une fois cet arbre posé après [node] nœuds et [leaf] feuilles. */
        fun placed(child: Int, node: Int, leaf: Int): Int = if (child >= 0) child + node else child - leaf

        /**
         * Vrai si [leafFrom] peut parcourir l'arbre sans sortir des tableaux ni tourner en rond (LightGBM
         * numérote toujours un nœud après son parent) et s'il ne contient que des seuils numériques, les
         * seuls que ce parcours sait lire.
         */
        fun VelovForecastTree.isWellFormed(variableCount: Int): Boolean {
            val nodes = features.size
            fun isChild(child: Int, parent: Int) = if (child >= 0) child in (parent + 1) until nodes else child.inv() < leaves.size
            if (thresholds.size != nodes || decisions.size != nodes || left.size != nodes || right.size != nodes) return false
            return isChild(root, -1) && (0 until nodes).all { node ->
                features[node] in 0 until variableCount && (decisions[node] and CATEGORICAL_BIT) == 0 &&
                    isChild(left[node], node) && isChild(right[node], node)
            }
        }
    }
}
