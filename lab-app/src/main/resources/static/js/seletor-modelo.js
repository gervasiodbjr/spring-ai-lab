// Liga um bloco .seletor-modelo (fragments/seletor-modelo.html).
// Ao trocar de provedor, lista os modelos dele (o 1º, padrão do yaml, já selecionado) e oferece
// "Outro modelo…" para digitar um nome que não está no yaml. O valor final fica em input.js-modelo.
function ligarSeletorModelo(raiz) {
    const OUTRO = '__outro__';
    const selectProvedor = raiz.querySelector('.js-provedor');
    const selectModelo = raiz.querySelector('.js-modelo-lista');
    const rotuloOutro = raiz.querySelector('.js-rotulo-outro');
    const inputOutro = raiz.querySelector('.js-modelo-outro');
    const inputModelo = raiz.querySelector('.js-modelo');

    const sincronizar = () => {
        const outro = selectModelo.value === OUTRO;
        rotuloOutro.hidden = !outro;
        inputOutro.required = outro;   // formulários (e o reportValidity) recusam "Outro" vazio
        inputModelo.value = outro ? inputOutro.value.trim() : selectModelo.value;
    };
    const atualizarModelos = () => {
        const modelos = (selectProvedor.selectedOptions[0]?.dataset.modelos || '').split(',').filter(Boolean);
        const opcao = (valor, texto) => Object.assign(document.createElement('option'), {value: valor, textContent: texto});
        selectModelo.replaceChildren(...modelos.map((m) => opcao(m, m)), opcao(OUTRO, inputOutro.dataset.outro || 'Outro modelo…'));
        inputOutro.value = '';
        sincronizar();
    };

    selectProvedor.addEventListener('change', atualizarModelos);
    selectModelo.addEventListener('change', () => {
        sincronizar();
        if (selectModelo.value === OUTRO) inputOutro.focus();
    });
    inputOutro.addEventListener('input', sincronizar);
    atualizarModelos();

    return {
        provedor: () => selectProvedor.value,
        tipo: () => selectProvedor.selectedOptions[0]?.dataset.tipo,
        modelo: () => inputModelo.value,
        valido: () => !inputOutro.required || inputOutro.reportValidity(),
    };
}
