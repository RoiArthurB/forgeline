package fr.arthurbrugiere.forgeline.file

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NotebooksTest {
    private val notebook = """
        {
          "cells": [
            {"cell_type": "markdown", "metadata": {}, "source": ["# Iris\n", "\n", "A *first* look."]},
            {"cell_type": "code", "execution_count": 3, "metadata": {}, "source": "import pandas as pd\ndf = pd.read_csv('iris.csv')", "outputs": [
              {"output_type": "stream", "name": "stdout", "text": ["loaded 150 rows\n"]},
              {"output_type": "stream", "name": "stderr", "text": "\u001b[33mwarning\u001b[0m: old pandas\n"},
              {"output_type": "execute_result", "execution_count": 3, "data": {"text/plain": ["   a  b\n", "0  1  2"], "text/html": ["<table></table>"]}, "metadata": {}},
              {"output_type": "display_data", "data": {"image/png": "iVBORw0K\nGgo=\n", "text/plain": ["<Figure size 640x480>"]}, "metadata": {}},
              {"output_type": "display_data", "data": {"text/markdown": "**done**", "text/plain": "done"}, "metadata": {}}
            ]},
            {"cell_type": "code", "execution_count": null, "metadata": {}, "source": [], "outputs": [
              {"output_type": "error", "ename": "ZeroDivisionError", "evalue": "division by zero", "traceback": ["\u001b[0;31m---\u001b[0m", "\u001b[0;31mZeroDivisionError\u001b[0m: division by zero"]}
            ]},
            {"cell_type": "raw", "metadata": {}, "source": "raw text"},
            {"cell_type": "heading", "source": "old"},
            "not a cell"
          ],
          "metadata": {"kernelspec": {"display_name": "Python 3", "language": "python", "name": "python3"}, "language_info": {"name": "python", "version": "3.12"}},
          "nbformat": 4,
          "nbformat_minor": 5
        }
    """.trimIndent()

    @Test
    fun a_notebook_reads_as_its_cells_and_what_they_printed() {
        val read = Notebooks.parse(notebook)!!

        assertThat(read.language).isEqualTo("python")
        assertThat(read.cells).hasSize(4)
        assertThat(read.cells[0]).isEqualTo(NotebookCell.Markdown("# Iris\n\nA *first* look."))
        val code = read.cells[1] as NotebookCell.Code
        assertThat(code.source).isEqualTo("import pandas as pd\ndf = pd.read_csv('iris.csv')")
        assertThat(code.executionCount).isEqualTo(3)
        assertThat(code.outputs).containsExactly(
            NotebookOutput.Text("loaded 150 rows\n"),
            NotebookOutput.Text("warning: old pandas\n", isError = true),
            NotebookOutput.Text("   a  b\n0  1  2"),
            NotebookOutput.Picture("image/png", "iVBORw0KGgo="),
            NotebookOutput.Markdown("**done**"),
        ).inOrder()
        assertThat(read.cells[3]).isEqualTo(NotebookCell.Raw("raw text"))
    }

    @Test
    fun an_error_shows_its_traceback_without_terminal_colours() {
        val failed = Notebooks.parse(notebook)!!.cells[2] as NotebookCell.Code

        assertThat(failed.executionCount).isNull()
        assertThat(failed.source).isEmpty()
        assertThat(failed.outputs).containsExactly(NotebookOutput.Text("---\nZeroDivisionError: division by zero", isError = true))
    }

    @Test
    fun a_picture_decodes_to_its_bytes() {
        val picture = (Notebooks.parse(notebook)!!.cells[1] as NotebookCell.Code).outputs[3] as NotebookOutput.Picture

        assertThat(picture.bytes!!.take(4).map { it.toInt() and 0xFF }).containsExactly(0x89, 0x50, 0x4E, 0x47).inOrder()
        assertThat(NotebookOutput.Picture("image/png", "%%%").bytes).isNull()
    }

    @Test
    fun the_kernel_language_is_the_fallback_and_an_error_without_traceback_names_itself() {
        val read = Notebooks.parse("""{"cells":[{"cell_type":"code","source":"1/0","outputs":[{"output_type":"error","ename":"ZeroDivisionError","evalue":"division by zero"}]}],"metadata":{"kernelspec":{"language":"julia"}}}""")!!

        assertThat(read.language).isEqualTo("julia")
        assertThat((read.cells.single() as NotebookCell.Code).outputs).containsExactly(NotebookOutput.Text("ZeroDivisionError: division by zero", isError = true))
    }

    @Test
    fun what_is_not_a_notebook_reads_as_nothing() {
        assertThat(Notebooks.parse("not json")).isNull()
        assertThat(Notebooks.parse("[]")).isNull()
        assertThat(Notebooks.parse("""{"worksheets":[]}""")).isNull()
        assertThat(Notebooks.parse("")).isNull()
        assertThat(Notebooks.isNotebook("analysis/Iris.IPYNB")).isTrue()
        assertThat(Notebooks.isNotebook("notes.md")).isFalse()
    }
}
