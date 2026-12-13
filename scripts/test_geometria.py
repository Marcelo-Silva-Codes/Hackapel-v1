"""
Testes da geometria (rodar na raiz do projeto):
  python -m unittest discover -s scripts -p "test_*.py"
"""

import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from geometria import Anel, Poligono, distancia_km  # noqa: E402

# Quadrado 0..10 com um buraco quadrado 4..6 no meio.
EXTERNO = [(0, 0), (10, 0), (10, 10), (0, 10)]
BURACO = [(4, 4), (6, 4), (6, 6), (4, 6)]


class TesteGeometria(unittest.TestCase):

    def test_ponto_dentro_e_fora_do_quadrado(self):
        anel = Anel(EXTERNO)
        self.assertTrue(anel.contem(5, 5))
        self.assertFalse(anel.contem(11, 5))
        self.assertFalse(anel.contem(-1, -1))

    def test_ponto_no_buraco_fica_fora(self):
        poligono = Poligono(EXTERNO, [BURACO])
        self.assertTrue(poligono.contem(2, 2))      # na parte "cheia"
        self.assertFalse(poligono.contem(5, 5))     # dentro do buraco
        self.assertTrue(poligono.contem(5, 8))      # acima do buraco, ainda dentro
        self.assertFalse(poligono.contem(15, 5))    # fora de tudo

    def test_poligono_concavo(self):
        # Forma de "U": o meio de cima (5, 8) fica fora.
        u = Poligono([(0, 0), (10, 0), (10, 10), (7, 10), (7, 3), (3, 3), (3, 10), (0, 10)])
        self.assertTrue(u.contem(1, 8))
        self.assertTrue(u.contem(9, 8))
        self.assertFalse(u.contem(5, 8))
        self.assertTrue(u.contem(5, 1))

    def test_centroide_do_quadrado(self):
        cx, cy = Poligono(EXTERNO).centroide()
        self.assertAlmostEqual(cx, 5)
        self.assertAlmostEqual(cy, 5)

    def test_haversine(self):
        # 1 grau de latitude ≈ 111,2 km
        self.assertAlmostEqual(distancia_km(0, 0, 1, 0), 111.19, places=1)
        self.assertEqual(distancia_km(-31.7, -52.3, -31.7, -52.3), 0)


if __name__ == "__main__":
    unittest.main()
